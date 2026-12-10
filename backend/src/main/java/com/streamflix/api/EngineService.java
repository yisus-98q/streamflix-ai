package com.streamflix.api;

import com.streamflix.engine.assistant.AssistantEngine;
import com.streamflix.engine.data.DataStore;
import com.streamflix.engine.data.DatasetGenerator;
import com.streamflix.engine.eval.Evaluator;
import com.streamflix.engine.model.Interaction;
import com.streamflix.engine.model.Scored;
import com.streamflix.engine.model.Title;
import com.streamflix.engine.model.User;
import com.streamflix.engine.rec.HybridRecommender;
import com.streamflix.engine.rec.Models;
import com.streamflix.engine.rec.Recommender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * Estado del motor dentro del backend: el DataStore en memoria (cargado desde la base de datos),
 * los modelos y el ultimo informe de evaluacion. Cada escritura va primero a la BD y luego a memoria.
 */
@Service
public class EngineService {
    private static final Logger log = LoggerFactory.getLogger(EngineService.class);

    private final Repository repo;
    private final DataStore store;
    // se reconstruyen al cambiar el catalogo (contenido y popularidad precalculan por titulo)
    private volatile Models models;
    private volatile AssistantEngine assistant;
    private volatile Evaluator.Report report;
    private volatile boolean evaluating;
    private final boolean evaluateOnStartup;

    public EngineService(Repository repo, @Value("${streamflix.datasets-dir}") String datasetsDir,
                         @Value("${streamflix.evaluate-on-startup}") boolean evaluateOnStartup) throws Exception {
        this.repo = repo;
        this.evaluateOnStartup = evaluateOnStartup;
        if (repo.isEmpty()) {
            DataStore generated = DatasetGenerator.generateDefault();
            repo.seed(generated);
            Path dir = Path.of(datasetsDir);
            if (!Files.exists(dir.resolve("interactions.csv"))) generated.writeCsv(dir);
            log.info("Base de datos sembrada con el dataset ficticio (semilla {})", DatasetGenerator.DEFAULT_SEED);
        }
        this.store = repo.load();
        this.models = Models.build(store, HybridRecommender.Weights.DEFAULT);
        this.assistant = new AssistantEngine(store, models);
        log.info("Motor listo: {} usuarios, {} titulos, {} interacciones", store.users().size(), store.titles().size(),
                store.allInteractions().size());
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() { if (evaluateOnStartup) runEvaluationAsync(); }

    public DataStore store() { return store; }
    public Models models() { return models; }
    public AssistantEngine assistant() { return assistant; }
    public Evaluator.Report report() { return report; }
    public boolean evaluating() { return evaluating; }

    public synchronized boolean runEvaluationAsync() {
        if (evaluating) return false;
        evaluating = true;
        CompletableFuture.runAsync(() -> {
            try {
                // se evalua sobre una copia para no bloquear ni mezclar con escrituras en curso
                report = new Evaluator(10, 5, DatasetGenerator.DEFAULT_SEED).run(store.withInteractions(store.allInteractions()));
                log.info("Evaluacion completada en {} ms; mejor modelo: {}", report.totalMs(), report.bestModel());
            } catch (Exception e) {
                log.error("Fallo la evaluacion", e);
            } finally {
                evaluating = false;
            }
        });
        return true;
    }

    /** Recomendador segun el nombre; el hibrido admite pesos propios por peticion. */
    public Recommender recommender(String model, Double wc, Double wb, Double wp) {
        if ((model == null || model.startsWith("hyb") || model.startsWith("hib")) && (wc != null || wb != null || wp != null)) {
            var d = HybridRecommender.Weights.DEFAULT;
            return new HybridRecommender(models.collaborative(), models.content(), models.popularity(),
                    new HybridRecommender.Weights(wc != null ? wc : d.collaborative(), wb != null ? wb : d.content(), wp != null ? wp : d.popularity()));
        }
        return models.byKey(model);
    }

    // ------------------------------------------------------------------ escrituras

    /** Registra una reproduccion: guarda el mayor porcentaje alcanzado y la calificacion si la hay. */
    public Interaction watch(int userId, int titleId, int percent, Integer rating) {
        Title t = requireTitle(titleId);
        requireUser(userId);
        Interaction old = store.interaction(userId, titleId);
        int pct = Math.max(0, Math.min(100, percent));
        boolean rewatch = old != null && old.completed() && pct >= 90;
        Interaction i = new Interaction(userId, titleId, Math.max(old == null ? 0 : old.watchMinutes(), t.totalMinutes() * pct / 100),
                rewatch ? pct : Math.max(pct, old == null ? 0 : old.percentCompleted()),
                rating != null ? Integer.valueOf(Math.max(1, Math.min(5, rating))) : old == null ? null : old.rating(),
                LocalDateTime.now().withNano(0), old != null && old.favorite(), (old == null ? 0 : old.rewatches()) + (rewatch ? 1 : 0));
        repo.upsert(i);
        store.upsert(i);
        return i;
    }

    public boolean toggleFavorite(int userId, int titleId) {
        requireTitle(titleId);
        requireUser(userId);
        Interaction old = store.interaction(userId, titleId);
        Interaction i = old == null
                ? new Interaction(userId, titleId, 0, 0, null, LocalDateTime.now().withNano(0), true, 0)
                : new Interaction(userId, titleId, old.watchMinutes(), old.percentCompleted(), old.rating(), old.watchedAt(), !old.favorite(), old.rewatches());
        repo.upsert(i);
        store.upsert(i);
        return i.favorite();
    }

    public User updatePreferences(int userId, List<String> genres, Boolean prefersRecent, String duration) {
        User u = requireUser(userId);
        List<String> valid = genres == null ? u.favoriteGenres()
                : genres.stream().filter(com.streamflix.engine.taxonomy.GenreTaxonomy.GENRES::contains).distinct().limit(5).toList();
        String dur = duration != null && List.of("CORTA", "MEDIA", "LARGA").contains(duration) ? duration : u.preferredDuration();
        User nu = new User(u.id(), u.name(), u.age(), valid.isEmpty() ? u.favoriteGenres() : valid,
                prefersRecent != null ? prefersRecent : u.prefersRecent(), dur);
        repo.updateUser(nu);
        store.updateUser(nu);
        return nu;
    }

    /** Crea (id == null) o reemplaza un titulo: BD, memoria y modelos. Devuelve el titulo guardado. */
    public synchronized Title saveTitle(Integer id, java.util.function.IntFunction<Title> build) {
        boolean isNew = id == null;
        if (!isNew) requireTitle(id);
        int tid = isNew ? store.titles().stream().mapToInt(Title::id).max().orElse(0) + 1 : id;
        Title t = build.apply(tid);
        if (isNew) repo.insertTitle(t); else repo.updateTitle(t);
        store.putTitle(t);
        Models m = Models.build(store, HybridRecommender.Weights.DEFAULT);
        assistant = new AssistantEngine(store, m);
        models = m;
        return t;
    }

    /** Alta de un cliente nuevo (sin historial): BD y memoria. */
    public synchronized User addUser(String name, int age, List<String> genres, boolean prefersRecent, String duration) {
        int id = store.users().stream().mapToInt(User::id).max().orElse(0) + 1;
        User u = new User(id, name, age, genres, prefersRecent, duration);
        repo.insertUser(u);
        store.updateUser(u);
        return u;
    }

    public User requireUser(int id) {
        User u = store.user(id);
        if (u == null) throw new NotFound("Usuario " + id + " no existe");
        return u;
    }

    public Title requireTitle(int id) {
        Title t = store.title(id);
        if (t == null) throw new NotFound("Título " + id + " no existe");
        return t;
    }

    public static class NotFound extends RuntimeException {
        public NotFound(String m) { super(m); }
    }

    /** Busca la puntuacion de un titulo concreto dentro del ranking completo de un modelo. */
    public Optional<Scored> scoreOf(Recommender r, int userId, int titleId) {
        Set<Integer> ex = store.seenBy(userId);
        ex.remove(titleId);
        return r.recommend(userId, 1000, ex).stream().filter(s -> s.titleId() == titleId).findFirst();
    }
}
