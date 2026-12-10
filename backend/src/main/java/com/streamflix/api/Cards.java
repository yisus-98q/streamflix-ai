package com.streamflix.api;

import com.streamflix.engine.data.DataStore;
import com.streamflix.engine.model.Scored;
import com.streamflix.engine.model.Title;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Convierte titulos/recomendaciones en tarjetas con el estado del usuario (progreso, favorito, mi lista). */
@Component
public class Cards {
    private final EngineService engine;
    private final Repository repo;
    private final MediaLibrary media;

    public Cards(EngineService engine, Repository repo, MediaLibrary media) {
        this.engine = engine; this.repo = repo; this.media = media;
    }

    public Set<Integer> myList(Integer userId) {
        return userId == null ? Set.of() : new HashSet<>(repo.myList(userId));
    }

    public List<Card> fromScored(Integer userId, List<Scored> list) {
        DataStore s = engine.store();
        Set<Integer> ml = myList(userId);
        Map<Integer, String> img = media.cardImages(list.stream().map(Scored::titleId).toList());
        return list.stream().map(x -> Card.of(s.title(x.titleId()), x,
                userId == null ? null : s.interaction(userId, x.titleId()), ml.contains(x.titleId()), img.get(x.titleId()))).toList();
    }

    public List<Card> fromTitles(Integer userId, List<Title> list) {
        DataStore s = engine.store();
        Set<Integer> ml = myList(userId);
        Map<Integer, String> img = media.cardImages(list.stream().map(Title::id).toList());
        return list.stream().map(t -> Card.of(t, null, userId == null ? null : s.interaction(userId, t.id()), ml.contains(t.id()),
                img.get(t.id()))).toList();
    }
}
