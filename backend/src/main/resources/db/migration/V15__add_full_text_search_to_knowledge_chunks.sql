-- Full-text side of hybrid retrieval (pgvector similarity + Postgres full-text, merged with RRF).
-- A generated column keeps the search vector in sync with content without any application code.
-- The first line of a chunk is "<note title> — <section heading>", so it is weighted A: a query word
-- that appears in the heading ranks above one that only appears in the body (weight D).
ALTER TABLE knowledge_chunks ADD COLUMN IF NOT EXISTS content_tsv tsvector
    GENERATED ALWAYS AS (
        setweight(to_tsvector('english', split_part(coalesce(content, ''), E'\n', 1)), 'A')
        || setweight(to_tsvector('english', coalesce(content, '')), 'D')
    ) STORED;

CREATE INDEX IF NOT EXISTS idx_knowledge_chunks_content_tsv ON knowledge_chunks USING GIN (content_tsv);
