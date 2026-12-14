package com.cvoptimizer.cv_backend.interview.rag.service;

import com.cvoptimizer.cv_backend.interview.ai.service.OpenAiResponsesClient;
import com.cvoptimizer.cv_backend.interview.rag.config.RagProperties;
import com.cvoptimizer.cv_backend.interview.rag.model.KnowledgeChunk;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Second-stage ranking: an LLM reads the question and each candidate chunk and grades how well the
 * chunk answers it. Embedding and keyword scores only measure overlap; the reranker can tell
 * "mentions HashMap" from "explains how HashMap handles collisions". If the call fails or AI is not
 * configured, the candidates keep their first-stage (RRF) order.
 */
@Service
public class LlmChunkReranker {

    // Enough of a note to judge relevance; keeps 20 candidates well inside a small prompt
    private static final int MAX_CHARS_PER_CHUNK = 900;
    private static final int MAX_OUTPUT_TOKENS = 800;

    private static final String DEVELOPER_PROMPT = """
            You rank knowledge-base passages for a technical interview coach. For the interview question,
            grade every passage by how useful it is for judging a candidate's answer to that question:
            3 = directly explains the concept the question asks about
            2 = covers part of it or a closely related concept the answer should mention
            1 = same general topic, but does not address the question
            0 = unrelated
            Grade each passage on its own merits. Return one grade for every passage id.
            """;

    private final OpenAiResponsesClient client;
    private final RagProperties ragProperties;

    public LlmChunkReranker(OpenAiResponsesClient client, RagProperties ragProperties) {
        this.client = client;
        this.ragProperties = ragProperties;
    }

    public boolean isAvailable() {
        return client.isConfigured();
    }

    /** Returns the candidates sorted by LLM grade (ties keep their input order), or unchanged on failure. */
    public List<KnowledgeChunk> rerank(String query, List<KnowledgeChunk> candidates) {
        if (candidates.size() < 2 || !isAvailable()) {
            return candidates;
        }

        Optional<JsonNode> result = client.requestJson(
                ragProperties.getRerankModel(),
                DEVELOPER_PROMPT,
                userPrompt(query, candidates),
                "passage_relevance_grades",
                schema(),
                MAX_OUTPUT_TOKENS);
        if (result.isEmpty()) {
            return candidates;
        }

        Map<Integer, Integer> grades = new HashMap<>();
        for (JsonNode grade : result.get().path("grades")) {
            int id = grade.path("id").asInt(-1);
            if (id >= 1 && id <= candidates.size()) {
                grades.put(id, Math.max(0, Math.min(3, grade.path("grade").asInt(0))));
            }
        }
        if (grades.size() < candidates.size()) {
            System.err.println("[RAG_RERANK] Got " + grades.size() + " grades for " + candidates.size()
                    + " passages; ungraded passages rank last");
        }

        List<Integer> order = new ArrayList<>();
        for (int i = 1; i <= candidates.size(); i++) {
            order.add(i);
        }
        // List.sort is stable: equal grades keep the RRF order
        order.sort(Comparator.comparing((Integer id) -> grades.getOrDefault(id, -1)).reversed());
        return order.stream().map(id -> candidates.get(id - 1)).toList();
    }

    private String userPrompt(String query, List<KnowledgeChunk> candidates) {
        StringBuilder prompt = new StringBuilder("Interview question:\n").append(query).append("\n\nPassages:\n");
        for (int i = 0; i < candidates.size(); i++) {
            String content = candidates.get(i).getContent();
            if (content.length() > MAX_CHARS_PER_CHUNK) {
                content = content.substring(0, MAX_CHARS_PER_CHUNK) + " ...";
            }
            prompt.append("\n[").append(i + 1).append("] ").append(content).append('\n');
        }
        return prompt.toString();
    }

    private Map<String, Object> schema() {
        Map<String, Object> grade = new LinkedHashMap<>();
        grade.put("type", "object");
        grade.put("additionalProperties", false);
        grade.put("properties", Map.of(
                "id", Map.of("type", "integer"),
                "grade", Map.of("type", "integer", "enum", List.of(0, 1, 2, 3))));
        grade.put("required", List.of("id", "grade"));

        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("additionalProperties", false);
        schema.put("properties", Map.of("grades", Map.of("type", "array", "items", grade)));
        schema.put("required", List.of("grades"));
        return schema;
    }
}
