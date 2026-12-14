package com.cvoptimizer.cv_backend.interview.rag.service;

import com.cvoptimizer.cv_backend.interview.ai.service.OpenAiResponsesClient;
import com.cvoptimizer.cv_backend.interview.rag.config.RagProperties;
import com.cvoptimizer.cv_backend.interview.rag.model.KnowledgeChunk;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LlmChunkRerankerTest {

    private final OpenAiResponsesClient client = mock(OpenAiResponsesClient.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private LlmChunkReranker reranker;
    private final List<KnowledgeChunk> candidates = List.of(chunk("a"), chunk("b"), chunk("c"));

    @BeforeEach
    void setUp() {
        reranker = new LlmChunkReranker(client, new RagProperties());
        when(client.isConfigured()).thenReturn(true);
    }

    @Test
    void sortsByGradeAndKeepsInputOrderForTies() throws Exception {
        givenResponse("""
                {"grades":[{"id":1,"grade":1},{"id":2,"grade":3},{"id":3,"grade":1}]}""");

        assertThat(reranker.rerank("q", candidates)).extracting(KnowledgeChunk::getChunkKey)
                .containsExactly("b", "a", "c");
    }

    @Test
    void ungradedAndOutOfRangeIdsRankLast() throws Exception {
        givenResponse("""
                {"grades":[{"id":3,"grade":2},{"id":7,"grade":3},{"id":1,"grade":0}]}""");

        assertThat(reranker.rerank("q", candidates)).extracting(KnowledgeChunk::getChunkKey)
                .containsExactly("c", "a", "b");
    }

    @Test
    void failedCallKeepsTheFirstStageOrder() {
        when(client.requestJson(anyString(), anyString(), anyString(), anyString(), any(), anyInt()))
                .thenReturn(Optional.empty());

        assertThat(reranker.rerank("q", candidates)).isEqualTo(candidates);
    }

    @Test
    void notConfiguredMeansNoCall() {
        when(client.isConfigured()).thenReturn(false);

        assertThat(reranker.rerank("q", candidates)).isEqualTo(candidates);
        verify(client, never()).requestJson(anyString(), anyString(), anyString(), anyString(), any(), anyInt());
    }

    private void givenResponse(String json) throws Exception {
        when(client.requestJson(anyString(), anyString(), anyString(), anyString(), any(), anyInt()))
                .thenReturn(Optional.of(objectMapper.readTree(json)));
    }

    private KnowledgeChunk chunk(String key) {
        KnowledgeChunk chunk = new KnowledgeChunk();
        chunk.setChunkKey(key);
        chunk.setContent("content of " + key);
        return chunk;
    }
}
