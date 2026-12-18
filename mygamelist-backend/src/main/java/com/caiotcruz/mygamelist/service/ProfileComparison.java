package com.caiotcruz.mygamelist.service;

import com.caiotcruz.mygamelist.dto.ComparisonEntry;
import com.caiotcruz.mygamelist.repository.UserGameListRepository;
import com.caiotcruz.mygamelist.repository.UserRepository;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@lombok.RequiredArgsConstructor
public class ProfileComparison {
    private final com.caiotcruz.mygamelist.service.ContentPolicy content;
    private final CommunitySafety safety;
    private final UserRepository users;
    private final UserGameListRepository library;
    private static final int MIN_PAIRS = 3;

    public record Game(Long rawgId, String title, String coverUrl, Integer mine, Integer theirs) {}
    public record Result(String name, Integer compatibility, int paired, int minimum,
                         int myTotal, int theirTotal, Integer ratings, Integer genres,
                         Integer overlap, Boolean sameFavorite, List<String> sharedGenres,
                         List<Game> common) {}

    @Transactional(readOnly = true)
    public Result compare(Long target) {
        Long viewer = safety.me().getId();
        if (viewer.equals(target)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Escolha outro perfil para comparar.");
        safety.requireVisible(viewer, target);
        var other = users.findById(target).filter(u -> u.isEnabled())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Perfil indisponível."));
        return calculate(viewer, other.getName(), content.visible(library.publicPlayedForComparison(viewer, target),ComparisonEntry::rawgId));
    }

    private static class Taste {
        final Map<Long, ComparisonEntry> games = new HashMap<>();
        final Map<String, Double> frequencies = new HashMap<>();
        int classified;
        Long favorite;

        void add(ComparisonEntry entry) {
            games.put(entry.rawgId(), entry);
            if (entry.favorite()) favorite = entry.rawgId();
            var labels = GenreMetadata.split(entry.genres());
            if (labels.isEmpty()) return;
            classified++;
            // Each game contributes one unit, split across its genres.
            for (String label : labels) frequencies.merge(label, 1.0 / labels.size(), Double::sum);
        }
    }

    private static Integer rating(Integer score) {
        return score != null && score > 0 && score <= 10 ? score : null;
    }

    static Result calculate(Long viewer, String name, List<ComparisonEntry> entries) {
        Taste a = new Taste(), b = new Taste();
        for (var e : entries) (viewer.equals(e.ownerId()) ? a : b).add(e);
        var common = new ArrayList<Game>();
        int pairs = 0, gaps = 0;
        for (var x : a.games.values()) {
            var y = b.games.get(x.rawgId());
            if (y == null) continue;
            Integer mine = rating(x.score()), theirs = rating(y.score());
            if (mine != null && theirs != null) {
                pairs++;
                gaps += Math.abs(mine - theirs);
            }
            common.add(new Game(x.rawgId(), x.title(), x.coverUrl(), mine, theirs));
        }
        common.sort(Comparator.comparing(Game::title, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                .thenComparing(Game::rawgId));
        var shared = new HashMap<String, Double>();
        for (var genre : a.frequencies.keySet()) {
            if (b.frequencies.containsKey(genre)) shared.put(genre, Math.min(
                    a.frequencies.get(genre) / a.classified, b.frequencies.get(genre) / b.classified));
        }
        var top = shared.entrySet().stream().sorted(Map.Entry.<String,Double>comparingByValue()
                .reversed().thenComparing(Map.Entry.comparingByKey())).limit(3).map(Map.Entry::getKey).toList();

        int left = a.games.size(), right = b.games.size();
        Integer ratings = pairs == 0 ? null : (int)Math.round(100 * (1 - gaps / (9.0 * pairs)));
        Integer genres = a.classified == 0 || b.classified == 0 ? null :
                (int)Math.round(100 * shared.values().stream().mapToDouble(Double::doubleValue).sum());
        Integer overlap = left == 0 || right == 0 ? null : (int)Math.round(200.0 * common.size() / (left + right));
        Boolean same = a.favorite == null || b.favorite == null ? null : a.favorite.equals(b.favorite);
        Integer score = null;
        if (pairs >= MIN_PAIRS) {
            int weighted = 45 * ratings + 15 * overlap;
            int weights = 60;
            if (genres != null) { weighted += 30 * genres; weights += 30; }
            if (same != null) { weighted += same ? 1000 : 0; weights += 10; }
            score = (int)Math.round(weighted / (double)weights);
        }
        return new Result(name, score, pairs, MIN_PAIRS, left, right, ratings, genres, overlap, same, top, common);
    }
}
