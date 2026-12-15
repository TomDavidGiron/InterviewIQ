package com.cvoptimizer.cv_backend.interview.rag.service;

import com.cvoptimizer.cv_backend.interview.rag.model.KnowledgeChunk;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ReciprocalRankFusionTest {

    @Test
    void chunkRankedInBothListsBeatsChunksRankedInOne() {
        List<KnowledgeChunk> vector = List.of(chunk("a"), chunk("b"), chunk("c"));
        List<KnowledgeChunk> keyword = List.of(chunk("d"), chunk("c"));

        List<KnowledgeChunk> fused = ReciprocalRankFusion.fuse(List.of(vector, keyword), 60);

        // c: 1/63 + 1/62 beats a and d (1/61 each); a ties d and wins by coming from the first list
        assertThat(fused).extracting(KnowledgeChunk::getChunkKey).containsExactly("c", "a", "d", "b");
    }

    @Test
    void emptyListsAreIgnored() {
        List<KnowledgeChunk> fused = ReciprocalRankFusion.fuse(List.of(List.of(chunk("a")), List.of()), 60);
        assertThat(fused).extracting(KnowledgeChunk::getChunkKey).containsExactly("a");
    }

    @Test
    void toOrTsQuery_keepsOnlyPlainWordsJoinedWithOr() {
        assertThat(ReciprocalRankFusion.toOrTsQuery("What's a HashMap? (collisions) & a|b !!"))
                .isEqualTo("what | hashmap | collisions");
    }

    @Test
    void toAndTsQuery_requiresEveryTerm() {
        assertThat(ReciprocalRankFusion.toAndTsQuery("Temporal dead zone?")).isEqualTo("temporal & dead & zone");
        assertThat(ReciprocalRankFusion.toAndTsQuery("index")).isEqualTo("index");
        assertThat(ReciprocalRankFusion.toAndTsQuery(null)).isEmpty();
    }

    @Test
    void toOrTsQuery_dropsDuplicatesAndHandlesNull() {
        assertThat(ReciprocalRankFusion.toOrTsQuery("index INDEX index")).isEqualTo("index");
        assertThat(ReciprocalRankFusion.toOrTsQuery(null)).isEmpty();
        assertThat(ReciprocalRankFusion.toOrTsQuery("? !")).isEmpty();
    }

    private KnowledgeChunk chunk(String key) {
        KnowledgeChunk chunk = new KnowledgeChunk();
        chunk.setChunkKey(key);
        chunk.setContent(key);
        return chunk;
    }
}
