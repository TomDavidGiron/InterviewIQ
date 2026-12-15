package com.cvoptimizer.cv_backend.interview.rag.service;

import com.cvoptimizer.cv_backend.interview.rag.config.RagProperties;
import com.cvoptimizer.cv_backend.interview.rag.model.KnowledgeChunk;
import com.cvoptimizer.cv_backend.interview.rag.repository.KnowledgeChunkVectorRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class RagService {

    // Fetch extra candidates so topic preference and the similarity floor still leave enough results
    private static final int CANDIDATE_MULTIPLIER = 3;

    private final EmbeddingService embeddingService;
    private final KnowledgeChunkVectorRepository repository;
    private final RagProperties ragProperties;
    private final LlmChunkReranker reranker;

    public RagService(
            EmbeddingService embeddingService,
            KnowledgeChunkVectorRepository repository,
            RagProperties ragProperties,
            LlmChunkReranker reranker
    ) {
        this.embeddingService = embeddingService;
        this.repository = repository;
        this.ragProperties = ragProperties;
        this.reranker = reranker;
    }

    public List<KnowledgeChunk> retrieveRelevantChunks(String query, Integer limit) {
        return retrieveRelevantChunks(query, Set.of(), limit);
    }

    /**
     * Returns up to {@code limit} chunks relevant to the query:
     * <ol>
     *   <li>vector search (pgvector cosine similarity), plus full-text search when hybrid is enabled,
     *       merged with reciprocal rank fusion;</li>
     *   <li>chunks below the similarity floor are dropped, so unrelated notes never reach a prompt;</li>
     *   <li>the top {@code rag.rerank-candidates} are regraded by an LLM when reranking is enabled;</li>
     *   <li>chunks tagged with one of {@code preferredTags} move ahead of chunks from other topics.</li>
     * </ol>
     */
    public List<KnowledgeChunk> retrieveRelevantChunks(String query, Collection<String> preferredTags, Integer limit) {
        if (query == null || query.isBlank()) {
            return List.of();
        }

        if (!embeddingService.isConfigured()) {
            // Hash embeddings produce meaningless similarity scores — skip RAG entirely.
            return List.of();
        }

        int actualLimit = (limit == null || limit <= 0)
                ? ragProperties.getSearchDefaultLimit()
                : limit;

        boolean rerank = ragProperties.isRerankEnabled() && reranker.isAvailable();
        int poolSize = actualLimit * CANDIDATE_MULTIPLIER;
        if (rerank) {
            poolSize = Math.max(poolSize, ragProperties.getRerankCandidates());
        }

        float[] embedding = embeddingService.embed(query);
        List<KnowledgeChunk> candidates = repository.searchSimilar(embedding, poolSize);
        Set<String> allTermMatches = Set.of();
        if (ragProperties.isHybridEnabled()) {
            List<KnowledgeChunk> keywordHits = repository.searchFullText(
                    ReciprocalRankFusion.toOrTsQuery(query), embedding, poolSize);
            candidates = ReciprocalRankFusion.fuse(List.of(candidates, keywordHits), ReciprocalRankFusion.DEFAULT_K);
            allTermMatches = allTermMatches(query, embedding, poolSize);
        }

        // The floor drops weak semantic matches. A chunk containing every term of the query passes anyway:
        // short keyword queries ("temporal dead zone") embed poorly, yet such an exact match is strong evidence.
        double minSimilarity = ragProperties.getSearchMinSimilarity();
        Set<String> exactMatches = allTermMatches;
        List<KnowledgeChunk> ranked = candidates.stream()
                .filter(chunk -> chunk.getSimilarity() >= minSimilarity
                        || (chunk.getChunkKey() != null && exactMatches.contains(chunk.getChunkKey())))
                .limit(poolSize)
                .toList();

        if (rerank) {
            int rerankCount = Math.min(ranked.size(), ragProperties.getRerankCandidates());
            List<KnowledgeChunk> reranked = new ArrayList<>(reranker.rerank(query, ranked.subList(0, rerankCount)));
            reranked.addAll(ranked.subList(rerankCount, ranked.size()));
            ranked = reranked;
        }

        Set<String> tags = normalize(preferredTags);
        return ranked.stream()
                // stable sort: keeps the ranking order within the on-topic and off-topic groups
                .sorted(Comparator.comparing((KnowledgeChunk chunk) -> !matchesAny(chunk, tags)))
                .limit(actualLimit)
                .toList();
    }

    /** Keys of chunks that contain every term of a query with at least two terms. */
    private Set<String> allTermMatches(String query, float[] embedding, int limit) {
        String andQuery = ReciprocalRankFusion.toAndTsQuery(query);
        if (!andQuery.contains("&")) {
            return Set.of();
        }
        return repository.searchFullText(andQuery, embedding, limit).stream()
                .map(KnowledgeChunk::getChunkKey)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    public List<String> retrieveContext(String query, Integer limit) {
        return retrieveContext(query, Set.of(), limit);
    }

    public List<String> retrieveContext(String query, Collection<String> preferredTags, Integer limit) {
        return retrieveRelevantChunks(query, preferredTags, limit)
                .stream()
                .map(KnowledgeChunk::getContent)
                .toList();
    }

    public int countChunks() {
        return repository.count();
    }

    private boolean matchesAny(KnowledgeChunk chunk, Set<String> tags) {
        if (tags.isEmpty() || chunk.getTags() == null) {
            return false;
        }
        return chunk.getTags().stream().anyMatch(tag -> tags.contains(tag.toLowerCase(Locale.ROOT)));
    }

    private Set<String> normalize(Collection<String> tags) {
        if (tags == null) {
            return Set.of();
        }
        return tags.stream()
                .filter(t -> t != null && !t.isBlank())
                .map(t -> t.trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
    }
}
