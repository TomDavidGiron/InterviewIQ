package com.cvoptimizer.cv_backend.interview.rag;

import com.cvoptimizer.cv_backend.interview.rag.config.RagProperties;
import com.cvoptimizer.cv_backend.interview.rag.model.KnowledgeChunk;
import com.cvoptimizer.cv_backend.interview.rag.repository.KnowledgeChunkVectorRepository;
import com.cvoptimizer.cv_backend.interview.rag.service.EmbeddingService;
import com.cvoptimizer.cv_backend.interview.rag.service.LlmChunkReranker;
import com.cvoptimizer.cv_backend.interview.rag.service.RagService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RagServiceTest {

    @Mock private EmbeddingService embeddingService;
    @Mock private KnowledgeChunkVectorRepository repository;
    @Mock private RagProperties ragProperties;
    @Mock private LlmChunkReranker reranker;

    private RagService service;

    @BeforeEach
    void setUp() {
        service = new RagService(embeddingService, repository, ragProperties, reranker);
    }

    @Test
    void retrieveRelevantChunks_blankQuery_returnsEmpty() {
        assertThat(service.retrieveRelevantChunks("  ", 5)).isEmpty();
        assertThat(service.retrieveRelevantChunks(null, 5)).isEmpty();
        verifyNoInteractions(embeddingService, repository);
    }

    @Test
    void retrieveRelevantChunks_embeddingNotConfigured_returnsEmpty() {
        when(embeddingService.isConfigured()).thenReturn(false);
        assertThat(service.retrieveRelevantChunks("What is a HashMap?", 5)).isEmpty();
        verifyNoInteractions(repository);
    }

    @Test
    void retrieveRelevantChunks_configured_callsEmbedAndRepository() {
        when(embeddingService.isConfigured()).thenReturn(true);
        when(ragProperties.getSearchDefaultLimit()).thenReturn(5);
        float[] fakeEmbedding = new float[]{0.1f, 0.2f, 0.3f};
        when(embeddingService.embed("What is a HashMap?")).thenReturn(fakeEmbedding);

        KnowledgeChunk chunk = new KnowledgeChunk();
        chunk.setContent("A HashMap stores key-value pairs using a hash table.");
        when(repository.searchSimilar(fakeEmbedding, 15)).thenReturn(List.of(chunk));

        List<KnowledgeChunk> result = service.retrieveRelevantChunks("What is a HashMap?", null);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getContent()).contains("HashMap");
        verify(embeddingService).embed("What is a HashMap?");
        verify(repository).searchSimilar(fakeEmbedding, 15);
    }

    @Test
    void retrieveRelevantChunks_customLimit_usedInsteadOfDefault() {
        when(embeddingService.isConfigured()).thenReturn(true);
        when(embeddingService.embed(any())).thenReturn(new float[]{0.5f});
        when(repository.searchSimilar(any(), eq(9))).thenReturn(List.of());

        service.retrieveRelevantChunks("concurrency", 3);

        verify(repository).searchSimilar(any(), eq(9));
        verify(ragProperties, never()).getSearchDefaultLimit();
    }

    @Test
    void retrieveContext_returnsContentStrings() {
        when(embeddingService.isConfigured()).thenReturn(true);
        when(ragProperties.getSearchDefaultLimit()).thenReturn(5);
        when(embeddingService.embed(any())).thenReturn(new float[]{0.1f});

        KnowledgeChunk c1 = new KnowledgeChunk();
        c1.setContent("Transactions ensure ACID properties.");
        KnowledgeChunk c2 = new KnowledgeChunk();
        c2.setContent("Rollback undoes uncommitted changes.");
        when(repository.searchSimilar(any(), anyInt())).thenReturn(List.of(c1, c2));

        List<String> context = service.retrieveContext("What are transactions?", null);

        assertThat(context).containsExactly(
                "Transactions ensure ACID properties.",
                "Rollback undoes uncommitted changes."
        );
    }

    @Test
    void retrieveRelevantChunks_dropsChunksBelowSimilarityFloor() {
        when(embeddingService.isConfigured()).thenReturn(true);
        when(ragProperties.getSearchMinSimilarity()).thenReturn(0.30);
        when(embeddingService.embed(any())).thenReturn(new float[]{0.1f});
        when(repository.searchSimilar(any(), anyInt())).thenReturn(List.of(
                chunk("relevant", 0.62, "sql"),
                chunk("unrelated", 0.12, "css")));

        List<KnowledgeChunk> result = service.retrieveRelevantChunks("What is an index?", List.of("sql"), 3);

        assertThat(result).extracting(KnowledgeChunk::getContent).containsExactly("relevant");
    }

    @Test
    void retrieveRelevantChunks_prefersChunksTaggedWithTheQuestionTopic() {
        when(embeddingService.isConfigured()).thenReturn(true);
        when(embeddingService.embed(any())).thenReturn(new float[]{0.1f});
        when(repository.searchSimilar(any(), anyInt())).thenReturn(List.of(
                chunk("java-locks", 0.70, "java"),
                chunk("sql-locks-1", 0.65, "sql"),
                chunk("sql-locks-2", 0.60, "SQL")));

        List<KnowledgeChunk> result = service.retrieveRelevantChunks("Explain row locking", List.of("sql"), 2);

        assertThat(result).extracting(KnowledgeChunk::getContent).containsExactly("sql-locks-1", "sql-locks-2");
    }

    @Test
    void hybrid_mergesVectorAndKeywordResultsWithRrf() {
        when(embeddingService.isConfigured()).thenReturn(true);
        when(ragProperties.isHybridEnabled()).thenReturn(true);
        float[] embedding = new float[]{0.1f};
        when(embeddingService.embed(any())).thenReturn(embedding);
        // "shared" is 2nd in both lists, so RRF puts it above each list's single first place
        when(repository.searchSimilar(embedding, 9)).thenReturn(List.of(
                chunk("vector-only", 0.70, "sql"), chunk("shared", 0.65, "sql")));
        when(repository.searchFullText("composite | index", embedding, 9)).thenReturn(List.of(
                chunk("keyword-only", 0.50, "sql"), chunk("shared", 0.65, "sql")));
        when(repository.searchFullText("composite & index", embedding, 9)).thenReturn(List.of());

        List<KnowledgeChunk> result = service.retrieveRelevantChunks("composite index", 3);

        assertThat(result).extracting(KnowledgeChunk::getContent)
                .containsExactly("shared", "vector-only", "keyword-only");
    }

    @Test
    void hybrid_keywordHitsBelowTheSimilarityFloorAreDropped() {
        when(embeddingService.isConfigured()).thenReturn(true);
        when(ragProperties.isHybridEnabled()).thenReturn(true);
        when(ragProperties.getSearchMinSimilarity()).thenReturn(0.30);
        when(embeddingService.embed(any())).thenReturn(new float[]{0.1f});
        when(repository.searchSimilar(any(), anyInt())).thenReturn(List.of(chunk("relevant", 0.60, "sql")));
        when(repository.searchFullText(any(), any(), anyInt())).thenReturn(List.of(chunk("word match only", 0.10, "css")));

        List<KnowledgeChunk> result = service.retrieveRelevantChunks("index", 3);

        assertThat(result).extracting(KnowledgeChunk::getContent).containsExactly("relevant");
    }

    @Test
    void hybrid_chunkContainingEveryQueryTermPassesTheFloor() {
        when(embeddingService.isConfigured()).thenReturn(true);
        when(ragProperties.isHybridEnabled()).thenReturn(true);
        when(ragProperties.getSearchMinSimilarity()).thenReturn(0.25);
        float[] embedding = new float[]{0.1f};
        when(embeddingService.embed(any())).thenReturn(embedding);
        KnowledgeChunk exact = keyedChunk("note:javascript:var-let-and-const", 0.11);
        KnowledgeChunk partial = keyedChunk("note:sql:isolation-levels", 0.12);
        when(repository.searchSimilar(any(), anyInt())).thenReturn(List.of());
        // "temporal dead zone" embeds poorly (0.11), but one chunk contains all three terms
        when(repository.searchFullText(eq("temporal | dead | zone"), any(), anyInt())).thenReturn(List.of(exact, partial));
        when(repository.searchFullText(eq("temporal & dead & zone"), any(), anyInt())).thenReturn(List.of(exact));

        List<KnowledgeChunk> result = service.retrieveRelevantChunks("temporal dead zone", 3);

        assertThat(result).extracting(KnowledgeChunk::getChunkKey).containsExactly("note:javascript:var-let-and-const");
    }

    @Test
    void rerank_widensThePoolAndUsesTheRerankedOrder() {
        when(embeddingService.isConfigured()).thenReturn(true);
        when(ragProperties.isRerankEnabled()).thenReturn(true);
        when(ragProperties.getRerankCandidates()).thenReturn(20);
        when(reranker.isAvailable()).thenReturn(true);
        when(embeddingService.embed(any())).thenReturn(new float[]{0.1f});
        List<KnowledgeChunk> firstStage = List.of(chunk("a", 0.7, "java"), chunk("b", 0.6, "java"), chunk("c", 0.5, "java"));
        when(repository.searchSimilar(any(), eq(20))).thenReturn(firstStage);
        when(reranker.rerank("q", firstStage)).thenReturn(List.of(firstStage.get(2), firstStage.get(0), firstStage.get(1)));

        List<KnowledgeChunk> result = service.retrieveRelevantChunks("q", 2);

        assertThat(result).extracting(KnowledgeChunk::getContent).containsExactly("c", "a");
    }

    @Test
    void rerank_skippedWhenNoAiIsAvailable() {
        when(embeddingService.isConfigured()).thenReturn(true);
        when(ragProperties.isRerankEnabled()).thenReturn(true);
        when(reranker.isAvailable()).thenReturn(false);
        when(embeddingService.embed(any())).thenReturn(new float[]{0.1f});
        when(repository.searchSimilar(any(), eq(6))).thenReturn(List.of(chunk("a", 0.7, "java")));

        assertThat(service.retrieveRelevantChunks("q", 2)).extracting(KnowledgeChunk::getContent).containsExactly("a");
        verify(reranker, never()).rerank(any(), any());
    }

    private KnowledgeChunk keyedChunk(String key, double similarity) {
        KnowledgeChunk chunk = chunk(key, similarity, "any");
        chunk.setChunkKey(key);
        return chunk;
    }

    private KnowledgeChunk chunk(String content, double similarity, String tag) {
        KnowledgeChunk chunk = new KnowledgeChunk();
        chunk.setContent(content);
        chunk.setSimilarity(similarity);
        chunk.setTags(List.of(tag));
        return chunk;
    }

    @Test
    void retrieveContext_notConfigured_returnsEmptyStrings() {
        when(embeddingService.isConfigured()).thenReturn(false);
        assertThat(service.retrieveContext("anything", 5)).isEmpty();
    }
}
