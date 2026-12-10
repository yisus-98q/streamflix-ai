package com.streamflix.api;

import com.streamflix.engine.data.DataStore;
import com.streamflix.engine.model.Interaction;
import com.streamflix.engine.model.Title;
import com.streamflix.engine.model.User;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.*;

/** Acceso a la base de datos con JdbcTemplate (SQL explicito, sin ORM). */
@Component
public class Repository {
    private final JdbcTemplate jdbc;

    public Repository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public boolean isEmpty() {
        return Objects.requireNonNullElse(jdbc.queryForObject("SELECT COUNT(*) FROM titles", Integer.class), 0) == 0;
    }

    @Transactional
    public void seed(DataStore s) {
        jdbc.batchUpdate("INSERT INTO titles VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)", s.titles().stream().map(t -> new Object[]{
                t.id(), t.title(), t.type(), String.join("|", t.genres()), t.subgenre(), t.year(), t.durationMin(), t.episodes(),
                t.director(), String.join("|", t.actors()), t.rating(), t.description(), String.join("|", t.keywords())}).toList());
        jdbc.batchUpdate("INSERT INTO users VALUES (?,?,?,?,?,?)", s.users().stream().map(u -> new Object[]{
                u.id(), u.name(), u.age(), String.join("|", u.favoriteGenres()), u.prefersRecent(), u.preferredDuration()}).toList());
        jdbc.batchUpdate("INSERT INTO interactions VALUES (?,?,?,?,?,?,?,?)", s.allInteractions().stream().map(this::row).toList());
    }

    public DataStore load() {
        List<Title> titles = jdbc.query("SELECT * FROM titles ORDER BY id", (r, n) -> new Title(r.getInt("id"), r.getString("title"),
                r.getString("title_type"), split(r.getString("genres")), r.getString("subgenre"), r.getInt("release_year"),
                r.getInt("duration_min"), r.getInt("episodes"), r.getString("director"), split(r.getString("actors")),
                r.getDouble("rating"), r.getString("description"), split(r.getString("keywords"))));
        List<User> users = jdbc.query("SELECT * FROM users ORDER BY id", (r, n) -> new User(r.getInt("id"), r.getString("name"),
                r.getInt("age"), split(r.getString("favorite_genres")), r.getBoolean("prefers_recent"), r.getString("preferred_duration")));
        List<Interaction> inter = jdbc.query("SELECT * FROM interactions", (r, n) -> new Interaction(r.getInt("user_id"),
                r.getInt("title_id"), r.getInt("watch_minutes"), r.getInt("percent_completed"), (Integer) r.getObject("rating"),
                r.getTimestamp("watched_at").toLocalDateTime(), r.getBoolean("favorite"), r.getInt("rewatches")));
        return new DataStore(titles, users, inter);
    }

    /** Inserta o actualiza (UPDATE y, si no existia, INSERT: valido en PostgreSQL y en H2). */
    public void upsert(Interaction i) {
        int n = jdbc.update("UPDATE interactions SET watch_minutes=?, percent_completed=?, rating=?, watched_at=?, favorite=?, rewatches=? "
                        + "WHERE user_id=? AND title_id=?", i.watchMinutes(), i.percentCompleted(), i.rating(),
                Timestamp.valueOf(i.watchedAt()), i.favorite(), i.rewatches(), i.userId(), i.titleId());
        if (n == 0) jdbc.update("INSERT INTO interactions VALUES (?,?,?,?,?,?,?,?)", row(i));
    }

    public void insertTitle(Title t) {
        jdbc.update("INSERT INTO titles VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)", t.id(), t.title(), t.type(), String.join("|", t.genres()),
                t.subgenre(), t.year(), t.durationMin(), t.episodes(), t.director(), String.join("|", t.actors()), t.rating(),
                t.description(), String.join("|", t.keywords()));
    }

    public void updateTitle(Title t) {
        jdbc.update("UPDATE titles SET title=?, title_type=?, genres=?, subgenre=?, release_year=?, duration_min=?, episodes=?, "
                        + "director=?, actors=?, rating=?, description=?, keywords=? WHERE id=?", t.title(), t.type(),
                String.join("|", t.genres()), t.subgenre(), t.year(), t.durationMin(), t.episodes(), t.director(),
                String.join("|", t.actors()), t.rating(), t.description(), String.join("|", t.keywords()), t.id());
    }

    public void insertUser(User u) {
        jdbc.update("INSERT INTO users VALUES (?,?,?,?,?,?)", u.id(), u.name(), u.age(), String.join("|", u.favoriteGenres()),
                u.prefersRecent(), u.preferredDuration());
    }

    public void updateUser(User u) {
        jdbc.update("UPDATE users SET favorite_genres=?, prefers_recent=?, preferred_duration=? WHERE id=?",
                String.join("|", u.favoriteGenres()), u.prefersRecent(), u.preferredDuration(), u.id());
    }

    public List<Integer> myList(int userId) {
        return jdbc.queryForList("SELECT title_id FROM my_list WHERE user_id=? ORDER BY added_at DESC", Integer.class, userId);
    }

    /** Agrega o quita de "Mi lista". Devuelve true si quedo en la lista. */
    public boolean toggleMyList(int userId, int titleId) {
        if (jdbc.update("DELETE FROM my_list WHERE user_id=? AND title_id=?", userId, titleId) > 0) return false;
        jdbc.update("INSERT INTO my_list VALUES (?,?,?)", userId, titleId, Timestamp.valueOf(LocalDateTime.now()));
        return true;
    }

    public void saveSurvey(int userId, int matches, int interesting, int satisfaction, boolean wouldReturn, String improvement, String model) {
        jdbc.update("INSERT INTO survey_responses (user_id, matches, interesting, satisfaction, would_return, improvement, model, created_at) "
                + "VALUES (?,?,?,?,?,?,?,?)", userId, matches, interesting, satisfaction, wouldReturn, improvement, model,
                Timestamp.valueOf(LocalDateTime.now()));
    }

    public List<Map<String, Object>> surveys() {
        return jdbc.queryForList("SELECT * FROM survey_responses ORDER BY created_at DESC");
    }

    private Object[] row(Interaction i) {
        return new Object[]{i.userId(), i.titleId(), i.watchMinutes(), i.percentCompleted(), i.rating(),
                Timestamp.valueOf(i.watchedAt()), i.favorite(), i.rewatches()};
    }

    private static List<String> split(String s) { return List.of(s.split("[|]")); }
}
