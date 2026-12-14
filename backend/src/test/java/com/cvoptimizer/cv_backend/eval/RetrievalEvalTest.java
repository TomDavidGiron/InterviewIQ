package com.cvoptimizer.cv_backend.eval;

import com.cvoptimizer.cv_backend.interview.rag.config.RagProperties;
import com.cvoptimizer.cv_backend.interview.rag.model.KnowledgeChunk;
import com.cvoptimizer.cv_backend.interview.rag.service.EmbeddingService;
import com.cvoptimizer.cv_backend.interview.rag.service.KnowledgeIndexer;
import com.cvoptimizer.cv_backend.interview.rag.service.RagService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Retrieval quality on the gold set, measured through the real RagService against real pgvector
 * and real OpenAI embeddings. Each retrieval mode is scored so the report shows what hybrid search
 * and reranking add; the thresholds apply to the mode application.properties configures for production.
 */
@EvalSpringTest
class RetrievalEvalTest {

    // Set from the first runs (2026-12-14: recall@5 1.000, MRR 0.968-1.000 depending on mode), with a
    // margin because reranking is an LLM call and can vary between runs. Raise them as the gold set gets harder.
    private static final double MIN_RECALL_AT_K = 0.95;
    private static final double MIN_MRR = 0.90;

    @Autowired private RagService ragService;
    @Autowired private RagProperties ragProperties;
    @Autowired private KnowledgeIndexer knowledgeIndexer;
    @Autowired private EmbeddingService embeddingService;

    private boolean originalHybrid;
    private boolean originalRerank;

    private enum Mode {
        VECTOR("vector only", false, false),
        VECTOR_RERANK("vector + LLM rerank", false, true),
        HYBRID("hybrid (vector + full-text, RRF)", true, false),
        HYBRID_RERANK("hybrid + LLM rerank", true, true);

        static Mode of(boolean hybrid, boolean rerank) {
            for (Mode mode : values()) {
                if (mode.hybrid == hybrid && mode.rerank == rerank) {
                    return mode;
                }
            }
            throw new IllegalStateException();
        }

        final String label;
        final boolean hybrid;
        final boolean rerank;

        Mode(String label, boolean hybrid, boolean rerank) {
            this.label = label;
            this.hybrid = hybrid;
            this.rerank = rerank;
        }
    }

    private record QueryResult(RetrievalGoldSet.Query query, List<String> retrieved, double recall, double reciprocalRank) {}

    private record ModeResult(Mode mode, List<QueryResult> results) {
        double recall() { return results.stream().mapToDouble(QueryResult::recall).average().orElse(0); }
        double mrr() { return results.stream().mapToDouble(QueryResult::reciprocalRank).average().orElse(0); }
        double recall(String kind) { return ofKind(kind).mapToDouble(QueryResult::recall).average().orElse(0); }
        double mrr(String kind) { return ofKind(kind).mapToDouble(QueryResult::reciprocalRank).average().orElse(0); }
        private java.util.stream.Stream<QueryResult> ofKind(String kind) {
            return results.stream().filter(r -> r.query().kind().equals(kind));
        }
    }

    @BeforeAll
    void indexKnowledgeNotes() {
        assertThat(System.getenv("OPENAI_API_KEY"))
                .as("The retrieval eval needs real embeddings: set OPENAI_API_KEY")
                .isNotBlank();
        // embedBatch throws instead of falling back to hash vectors, so a bad key fails here, loudly
        assertThat(embeddingService.embedBatch(List.of("probe"))).hasSize(1);

        KnowledgeIndexer.IndexResult indexed = knowledgeIndexer.index();
        assertThat(indexed.notes()).isPositive();

        originalHybrid = ragProperties.isHybridEnabled();
        originalRerank = ragProperties.isRerankEnabled();
    }

    @AfterAll
    void restoreProperties() {
        ragProperties.setHybridEnabled(originalHybrid);
        ragProperties.setRerankEnabled(originalRerank);
    }

    @Test
    void retrievalMeetsRecallAndMrrThresholds() {
        RetrievalGoldSet gold = RetrievalGoldSet.load();

        Map<Mode, ModeResult> byMode = new LinkedHashMap<>();
        for (Mode mode : Mode.values()) {
            byMode.put(mode, run(gold, mode));
        }

        printReport(gold, byMode);

        ModeResult production = byMode.get(productionMode());
        assertThat(production.recall()).as("recall@%d (%s)", gold.k(), production.mode().label).isGreaterThanOrEqualTo(MIN_RECALL_AT_K);
        assertThat(production.mrr()).as("MRR@%d (%s)", gold.k(), production.mode().label).isGreaterThanOrEqualTo(MIN_MRR);
    }

    /** The mode the application is configured to run with (rag.hybrid-enabled / rag.rerank-enabled). */
    private Mode productionMode() {
        return Mode.of(originalHybrid, originalRerank);
    }

    private ModeResult run(RetrievalGoldSet gold, Mode mode) {
        ragProperties.setHybridEnabled(mode.hybrid);
        ragProperties.setRerankEnabled(mode.rerank);

        List<QueryResult> results = new ArrayList<>();
        for (RetrievalGoldSet.Query query : gold.queries()) {
            // No preferred tags: measure retrieval itself, not the topic preference applied afterwards
            List<String> retrieved = ragService.retrieveRelevantChunks(query.query(), Set.of(), gold.k()).stream()
                    .map(KnowledgeChunk::getChunkKey)
                    .toList();
            Set<String> relevant = Set.copyOf(query.relevant());
            results.add(new QueryResult(query, retrieved,
                    RetrievalMetrics.recallAtK(retrieved, relevant, gold.k()),
                    RetrievalMetrics.reciprocalRank(retrieved, relevant, gold.k())));
        }
        return new ModeResult(mode, results);
    }

    private void printReport(RetrievalGoldSet gold, Map<Mode, ModeResult> byMode) {
        int k = gold.k();
        StringBuilder out = new StringBuilder();
        out.append("\n=== Retrieval eval: ").append(gold.queries().size()).append(" queries, k=").append(k).append(" ===\n");
        out.append(String.format(Locale.ROOT, "%-34s %10s %8s   %-22s %-22s %-22s%n", "mode", "recall@" + k, "MRR",
                "bank (recall/MRR)", "paraphrase", "keyword"));
        for (ModeResult result : byMode.values()) {
            out.append(String.format(Locale.ROOT, "%-34s %10.3f %8.3f   %-22s %-22s %-22s%n",
                    result.mode().label, result.recall(), result.mrr(),
                    pair(result, "bank"), pair(result, "paraphrase"), pair(result, "keyword")));
        }

        ModeResult production = byMode.get(productionMode());
        List<QueryResult> imperfect = production.results().stream().filter(r -> r.reciprocalRank() < 1.0).toList();
        out.append("\nProduction mode: ").append(production.mode().label).append('\n');
        out.append("Queries where the first result was not relevant: ").append(imperfect.size()).append('\n');
        for (QueryResult r : imperfect) {
            out.append("  ").append(r.query().id()).append("  RR=").append(String.format(Locale.ROOT, "%.2f", r.reciprocalRank()))
                    .append("  expected ").append(r.query().relevant()).append('\n')
                    .append("      got ").append(r.retrieved()).append('\n');
        }
        out.append(String.format(Locale.ROOT, "Thresholds: recall@%d >= %.2f, MRR >= %.2f%n", k, MIN_RECALL_AT_K, MIN_MRR));
        System.out.println(out);
    }

    private String pair(ModeResult result, String kind) {
        return String.format(Locale.ROOT, "%.3f / %.3f", result.recall(kind), result.mrr(kind));
    }
}
