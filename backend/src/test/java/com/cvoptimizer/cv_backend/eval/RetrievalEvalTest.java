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

    // Production mode (hybrid + rerank) on the 169-query gold set, 2026-12-15: recall@5 0.997, MRR 0.978,
    // hit@1 0.957, out-of-scope 6/6 empty. The margin allows for run-to-run variation of the LLM reranker.
    private static final double MIN_RECALL_AT_K = 0.97;
    private static final double MIN_MRR = 0.94;
    private static final double MIN_HIT_AT_1 = 0.92;
    /** Share of out-of-scope queries that must return nothing (5 of 6). */
    private static final double MIN_OUT_OF_SCOPE_EMPTY = 0.83;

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

    private record QueryResult(RetrievalGoldSet.Query query, List<String> retrieved, double recall, double reciprocalRank,
                               double hitAt1) {}

    /** Recall, MRR and hit@1 cover in-scope queries; out-of-scope queries are scored by what they wrongly return. */
    private record ModeResult(Mode mode, List<QueryResult> results) {
        double recall() { return inScope().mapToDouble(QueryResult::recall).average().orElse(0); }
        double mrr() { return inScope().mapToDouble(QueryResult::reciprocalRank).average().orElse(0); }
        double hitAt1() { return inScope().mapToDouble(QueryResult::hitAt1).average().orElse(0); }
        double recall(String kind) { return ofKind(kind).mapToDouble(QueryResult::recall).average().orElse(0); }
        double mrr(String kind) { return ofKind(kind).mapToDouble(QueryResult::reciprocalRank).average().orElse(0); }
        /** Out-of-scope queries that returned nothing, the correct answer. */
        double outOfScopeEmpty() {
            return results.stream().filter(r -> r.query().outOfScope())
                    .mapToDouble(r -> r.retrieved().isEmpty() ? 1 : 0).average().orElse(1);
        }
        private java.util.stream.Stream<QueryResult> inScope() {
            return results.stream().filter(r -> !r.query().outOfScope());
        }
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
        assertThat(production.hitAt1()).as("hit@1 (%s)", production.mode().label).isGreaterThanOrEqualTo(MIN_HIT_AT_1);
        assertThat(production.outOfScopeEmpty()).as("out-of-scope queries returning nothing (%s)", production.mode().label)
                .isGreaterThanOrEqualTo(MIN_OUT_OF_SCOPE_EMPTY);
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
            if (query.outOfScope()) {
                results.add(new QueryResult(query, retrieved, 0, 0, 0));
                continue;
            }
            Set<String> relevant = Set.copyOf(query.relevant());
            results.add(new QueryResult(query, retrieved,
                    RetrievalMetrics.recallAtK(retrieved, relevant, gold.k()),
                    RetrievalMetrics.reciprocalRank(retrieved, relevant, gold.k()),
                    RetrievalMetrics.reciprocalRank(retrieved, relevant, 1)));
        }
        return new ModeResult(mode, results);
    }

    private void printReport(RetrievalGoldSet gold, Map<Mode, ModeResult> byMode) {
        int k = gold.k();
        StringBuilder out = new StringBuilder();
        List<String> inScopeKinds = RetrievalGoldSet.KINDS.stream().filter(kind -> !kind.equals(RetrievalGoldSet.OUT_OF_SCOPE)).toList();
        out.append("\n=== Retrieval eval: ").append(gold.queries().size()).append(" queries, k=").append(k).append(" ===\n");
        out.append(String.format(Locale.ROOT, "%-34s %9s %7s %7s %9s", "mode", "recall@" + k, "MRR", "hit@1", "OOS empty"));
        for (String kind : inScopeKinds) {
            out.append(String.format(Locale.ROOT, "   %-13s", kind + " (" + gold.queries().stream().filter(q -> q.kind().equals(kind)).count() + ")"));
        }
        out.append("\n");
        for (ModeResult result : byMode.values()) {
            out.append(String.format(Locale.ROOT, "%-34s %9.3f %7.3f %7.3f %9.2f",
                    result.mode().label, result.recall(), result.mrr(), result.hitAt1(), result.outOfScopeEmpty()));
            for (String kind : inScopeKinds) {
                out.append("   ").append(pair(result, kind));
            }
            out.append("\n");
        }
        out.append("(per kind: recall / MRR; OOS empty: share of out-of-scope queries that correctly returned nothing)\n");

        ModeResult production = byMode.get(productionMode());
        List<QueryResult> imperfect = production.results().stream()
                .filter(r -> r.query().outOfScope() ? !r.retrieved().isEmpty() : r.reciprocalRank() < 1.0)
                .toList();
        out.append("\nProduction mode: ").append(production.mode().label).append('\n');
        out.append("Queries where the first result was not relevant (or out-of-scope queries that got results): ")
                .append(imperfect.size()).append('\n');
        for (QueryResult r : imperfect) {
            out.append("  ").append(r.query().id()).append("  RR=").append(String.format(Locale.ROOT, "%.2f", r.reciprocalRank()))
                    .append("  expected ").append(r.query().relevant()).append('\n')
                    .append("      got ").append(r.retrieved()).append('\n');
        }
        out.append(String.format(Locale.ROOT, "Thresholds: recall@%d >= %.2f, MRR >= %.2f, hit@1 >= %.2f, out-of-scope empty >= %.2f%n",
                k, MIN_RECALL_AT_K, MIN_MRR, MIN_HIT_AT_1, MIN_OUT_OF_SCOPE_EMPTY));
        System.out.println(out);
    }

    private String pair(ModeResult result, String kind) {
        return String.format(Locale.ROOT, "%.2f / %.2f  ", result.recall(kind), result.mrr(kind));
    }
}
