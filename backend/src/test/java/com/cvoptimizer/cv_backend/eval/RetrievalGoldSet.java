package com.cvoptimizer.cv_backend.eval;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;

/** src/test/resources/eval/retrieval-gold.json: queries with the chunk ids that should be retrieved. */
public record RetrievalGoldSet(String description, int k, List<Query> queries) {

    public record Query(String id, String kind, String query, List<String> relevant) {}

    static final String RESOURCE = "/eval/retrieval-gold.json";

    public static RetrievalGoldSet load() {
        try (InputStream in = RetrievalGoldSet.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("Missing test resource " + RESOURCE);
            }
            return new ObjectMapper()
                    .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, true)
                    .readValue(in, RetrievalGoldSet.class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
