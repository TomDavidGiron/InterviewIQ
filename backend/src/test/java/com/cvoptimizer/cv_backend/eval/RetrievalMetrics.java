package com.cvoptimizer.cv_backend.eval;

import java.util.Collection;
import java.util.List;

/** Standard ranking metrics over one query's retrieved ids (best first). */
public final class RetrievalMetrics {

    private RetrievalMetrics() {}

    /** Share of the relevant ids that appear in the first k results. */
    public static double recallAtK(List<String> retrieved, Collection<String> relevant, int k) {
        if (relevant.isEmpty()) {
            throw new IllegalArgumentException("A gold query needs at least one relevant id");
        }
        long found = retrieved.stream().limit(k).distinct().filter(relevant::contains).count();
        return (double) found / relevant.size();
    }

    /** 1 / rank of the first relevant result within the first k, or 0 if none is there. */
    public static double reciprocalRank(List<String> retrieved, Collection<String> relevant, int k) {
        for (int i = 0; i < Math.min(k, retrieved.size()); i++) {
            if (relevant.contains(retrieved.get(i))) {
                return 1.0 / (i + 1);
            }
        }
        return 0.0;
    }
}
