package com.cvoptimizer.cv_backend.interview.rag.service;

import com.cvoptimizer.cv_backend.interview.rag.model.KnowledgeChunk;

import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Merges ranked lists with Reciprocal Rank Fusion: score(chunk) = sum over lists of 1 / (k + rank).
 * RRF only looks at ranks, so it can combine a cosine-similarity ranking with a ts_rank ranking
 * even though their raw scores are on different scales.
 */
public final class ReciprocalRankFusion {

    /** The constant from the original RRF paper (Cormack et al., 2009); damps the weight of the top ranks. */
    public static final int DEFAULT_K = 60;

    private ReciprocalRankFusion() {}

    public static List<KnowledgeChunk> fuse(List<List<KnowledgeChunk>> rankings, int k) {
        Map<String, KnowledgeChunk> chunks = new LinkedHashMap<>();
        Map<String, Double> scores = new LinkedHashMap<>();

        for (List<KnowledgeChunk> ranking : rankings) {
            for (int i = 0; i < ranking.size(); i++) {
                KnowledgeChunk chunk = ranking.get(i);
                String key = identity(chunk);
                chunks.putIfAbsent(key, chunk);
                scores.merge(key, 1.0 / (k + i + 1), Double::sum);
            }
        }

        // Sorting is stable, so ties keep first-seen order (the first list passed in wins)
        return scores.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue(Comparator.reverseOrder()))
                .map(entry -> chunks.get(entry.getKey()))
                .toList();
    }

    /**
     * Turns free text into an OR tsquery such as "hashmap | collision | bucket". Only [a-z0-9] tokens
     * are kept, so user text can never inject tsquery operators; Postgres drops English stop words.
     */
    public static String toOrTsQuery(String text) {
        return String.join(" | ", queryTerms(text));
    }

    /** The same terms joined with AND: matches only chunks that contain every term. */
    public static String toAndTsQuery(String text) {
        return String.join(" & ", queryTerms(text));
    }

    private static Set<String> queryTerms(String text) {
        if (text == null) {
            return Set.of();
        }
        return Arrays.stream(text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+"))
                .filter(token -> token.length() > 1)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static String identity(KnowledgeChunk chunk) {
        return chunk.getChunkKey() != null ? chunk.getChunkKey() : "content:" + chunk.getContent();
    }
}
