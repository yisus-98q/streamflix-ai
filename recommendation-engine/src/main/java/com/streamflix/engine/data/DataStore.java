package com.streamflix.engine.data;

import com.streamflix.engine.model.Interaction;
import com.streamflix.engine.model.Title;
import com.streamflix.engine.model.User;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Almacen en memoria de usuarios, titulos e interacciones, con indices por usuario y por titulo.
 * Los modelos leen de aqui; el backend lo llena desde la base de datos.
 * {@link #version()} cambia en cada escritura para que los modelos sepan cuando recalcular.
 */
public class DataStore {
    // ordenados por id y seguros ante lecturas concurrentes: el backend agrega titulos y usuarios en caliente
    private final Map<Integer, Title> titles = new ConcurrentSkipListMap<>();
    private final Map<Integer, User> users = new ConcurrentSkipListMap<>();
    private final Map<Integer, Map<Integer, Interaction>> byUser = new ConcurrentHashMap<>();
    private final AtomicLong version = new AtomicLong();

    public DataStore(Collection<Title> titles, Collection<User> users, Collection<Interaction> interactions) {
        titles.forEach(t -> this.titles.put(t.id(), t));
        users.forEach(u -> this.users.put(u.id(), u));
        interactions.forEach(this::put);
    }

    /** Copia con los mismos titulos y usuarios pero solo las interacciones dadas (para entrenar/evaluar). */
    public DataStore withInteractions(Collection<Interaction> subset) {
        return new DataStore(titles.values(), users.values(), subset);
    }

    private void put(Interaction i) {
        byUser.computeIfAbsent(i.userId(), k -> new ConcurrentHashMap<>()).put(i.titleId(), i);
    }

    /** Inserta o reemplaza la interaccion (usuario, titulo). */
    public void upsert(Interaction i) {
        put(i);
        version.incrementAndGet();
    }

    /** Inserta o reemplaza un usuario. */
    public synchronized void updateUser(User u) {
        users.put(u.id(), u);
        version.incrementAndGet();
    }

    /** Inserta o reemplaza un titulo. Los modelos que precalculan por titulo deben reconstruirse despues. */
    public synchronized void putTitle(Title t) {
        titles.put(t.id(), t);
        version.incrementAndGet();
    }

    public long version() { return version.get(); }

    public Collection<Title> titles() { return titles.values(); }
    public Title title(int id) { return titles.get(id); }
    public Collection<User> users() { return users.values(); }
    public User user(int id) { return users.get(id); }

    public Collection<Interaction> interactionsOf(int userId) {
        return byUser.getOrDefault(userId, Map.of()).values();
    }

    public Interaction interaction(int userId, int titleId) {
        return byUser.getOrDefault(userId, Map.of()).get(titleId);
    }

    public Set<Integer> seenBy(int userId) {
        return new HashSet<>(byUser.getOrDefault(userId, Map.of()).keySet());
    }

    public List<Interaction> allInteractions() {
        List<Interaction> all = new ArrayList<>();
        byUser.values().forEach(m -> all.addAll(m.values()));
        return all;
    }

    // ---------------------------------------------------------------- CSV

    private static final String SEP = ";";

    /** Escribe titles.csv, users.csv e interactions.csv en la carpeta indicada. */
    public void writeCsv(Path dir) throws IOException {
        Files.createDirectories(dir);
        List<String> t = new ArrayList<>(List.of("# DATOS FICTICIOS DE DEMOSTRACION - StreamFlix AI",
                "id;title;type;genres;subgenre;year;duration_min;episodes;director;actors;rating;description;keywords"));
        for (Title x : titles.values())
            t.add(String.join(SEP, "" + x.id(), x.title(), x.type(), String.join("|", x.genres()), x.subgenre(),
                    "" + x.year(), "" + x.durationMin(), "" + x.episodes(), x.director(), String.join("|", x.actors()),
                    "" + x.rating(), x.description(), String.join("|", x.keywords())));
        List<String> u = new ArrayList<>(List.of("# DATOS FICTICIOS DE DEMOSTRACION - StreamFlix AI",
                "id;name;age;favorite_genres;prefers_recent;preferred_duration"));
        for (User x : users.values())
            u.add(String.join(SEP, "" + x.id(), x.name(), "" + x.age(), String.join("|", x.favoriteGenres()),
                    "" + x.prefersRecent(), x.preferredDuration()));
        List<String> i = new ArrayList<>(List.of("# DATOS FICTICIOS DE DEMOSTRACION - StreamFlix AI",
                "user_id;title_id;watch_minutes;percent_completed;rating;watched_at;favorite;rewatches"));
        for (Interaction x : allInteractions().stream()
                .sorted(Comparator.comparing(Interaction::watchedAt)).toList())
            i.add(String.join(SEP, "" + x.userId(), "" + x.titleId(), "" + x.watchMinutes(), "" + x.percentCompleted(),
                    x.rating() == null ? "" : "" + x.rating(), x.watchedAt().toString(), "" + x.favorite(), "" + x.rewatches()));
        Files.write(dir.resolve("titles.csv"), t, StandardCharsets.UTF_8);
        Files.write(dir.resolve("users.csv"), u, StandardCharsets.UTF_8);
        Files.write(dir.resolve("interactions.csv"), i, StandardCharsets.UTF_8);
    }

    public static DataStore readCsv(Path dir) throws IOException {
        List<Title> titles = rows(dir.resolve("titles.csv")).stream().map(c -> new Title(
                Integer.parseInt(c[0]), c[1], c[2], List.of(c[3].split("[|]")), c[4], Integer.parseInt(c[5]),
                Integer.parseInt(c[6]), Integer.parseInt(c[7]), c[8], List.of(c[9].split("[|]")),
                Double.parseDouble(c[10]), c[11], List.of(c[12].split("[|]")))).toList();
        List<User> users = rows(dir.resolve("users.csv")).stream().map(c -> new User(
                Integer.parseInt(c[0]), c[1], Integer.parseInt(c[2]), List.of(c[3].split("[|]")),
                Boolean.parseBoolean(c[4]), c[5])).toList();
        List<Interaction> inter = rows(dir.resolve("interactions.csv")).stream().map(c -> new Interaction(
                Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2]), Integer.parseInt(c[3]),
                c[4].isEmpty() ? null : Integer.valueOf(c[4]), LocalDateTime.parse(c[5]),
                Boolean.parseBoolean(c[6]), Integer.parseInt(c[7]))).toList();
        return new DataStore(titles, users, inter);
    }

    private static List<String[]> rows(Path file) throws IOException {
        return Files.readAllLines(file, StandardCharsets.UTF_8).stream()
                .skip(2) // comentario + cabecera
                .filter(l -> !l.isBlank())
                .map(l -> l.split(SEP, -1)).toList();
    }
}
