package com.cvoptimizer.cv_backend.eval;

import com.cvoptimizer.cv_backend.interview.rag.service.KnowledgeNoteLoader;
import com.cvoptimizer.cv_backend.interview.rag.service.KnowledgeNoteLoader.KnowledgeNote;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Runs in the normal suite: checks the metric maths and that the gold set still matches the notes. */
class RetrievalMetricsTest {

    @Test
    void recallAtK_countsRelevantIdsInTheFirstK() {
        List<String> retrieved = List.of("a", "x", "b", "y", "z", "c");
        assertThat(RetrievalMetrics.recallAtK(retrieved, Set.of("a", "b", "c"), 5)).isCloseTo(2.0 / 3, within(1e-9));
        assertThat(RetrievalMetrics.recallAtK(retrieved, Set.of("c"), 5)).isZero();
        assertThat(RetrievalMetrics.recallAtK(List.of(), Set.of("a"), 5)).isZero();
    }

    @Test
    void reciprocalRank_usesTheFirstRelevantResult() {
        assertThat(RetrievalMetrics.reciprocalRank(List.of("a", "b"), Set.of("a"), 5)).isEqualTo(1.0);
        assertThat(RetrievalMetrics.reciprocalRank(List.of("x", "y", "a", "b"), Set.of("a", "b"), 5)).isCloseTo(1.0 / 3, within(1e-9));
        assertThat(RetrievalMetrics.reciprocalRank(List.of("x", "y", "z", "w", "v", "a"), Set.of("a"), 5)).isZero();
    }

    @Test
    void goldSet_referencesOnlyChunksThatExist() {
        RetrievalGoldSet gold = RetrievalGoldSet.load();
        Set<String> chunkKeys = new KnowledgeNoteLoader().loadAll().stream()
                .map(KnowledgeNote::chunkKey)
                .collect(Collectors.toSet());

        assertThat(gold.k()).isPositive();
        assertThat(gold.queries()).extracting(RetrievalGoldSet.Query::id).doesNotHaveDuplicates();
        for (RetrievalGoldSet.Query query : gold.queries()) {
            assertThat(query.query()).as(query.id()).isNotBlank();
            assertThat(query.kind()).as(query.id()).isIn(RetrievalGoldSet.KINDS);
            if (query.outOfScope()) {
                assertThat(query.relevant()).as(query.id()).isEmpty();
            } else {
                assertThat(query.relevant()).as(query.id()).isNotEmpty();
            }
            if (query.kind().equals("multi")) {
                assertThat(query.relevant()).as(query.id() + " needs at least two notes").hasSizeGreaterThanOrEqualTo(2);
            }
            assertThat(chunkKeys).as("chunk ids of " + query.id()).containsAll(query.relevant());
        }
    }
}
