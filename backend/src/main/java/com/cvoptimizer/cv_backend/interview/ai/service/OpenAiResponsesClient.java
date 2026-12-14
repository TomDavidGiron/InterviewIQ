package com.cvoptimizer.cv_backend.interview.ai.service;

import com.cvoptimizer.cv_backend.interview.ai.config.AiEvaluationProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Small wrapper around the OpenAI Responses API for calls that must return JSON matching a schema
 * (structured outputs). Uses the API key and base URL from ai.evaluation.*. Failures are logged
 * and returned as empty, so every caller can fall back to its non-AI path.
 */
@Component
public class OpenAiResponsesClient {

    private final AiEvaluationProperties properties;
    private final ObjectMapper objectMapper;
    private final RestTemplate restTemplate;

    public OpenAiResponsesClient(AiEvaluationProperties properties, ObjectMapper objectMapper, RestTemplate restTemplate) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.restTemplate = restTemplate;
    }

    public boolean isConfigured() {
        return properties.isConfigured();
    }

    /** Returns the model's JSON output parsed into a tree, or empty if the call or parsing failed. */
    public Optional<JsonNode> requestJson(String model,
                                          String developerPrompt,
                                          String userPrompt,
                                          String schemaName,
                                          Map<String, Object> schema,
                                          int maxOutputTokens) {
        if (!isConfigured()) {
            return Optional.empty();
        }
        try {
            String text = call(model, developerPrompt, userPrompt, schemaName, schema, maxOutputTokens);
            if (text == null || text.isBlank()) {
                System.err.println("[OPENAI] " + schemaName + ": empty output");
                return Optional.empty();
            }
            return Optional.of(objectMapper.readTree(text));
        } catch (RestClientException | JsonProcessingException e) {
            System.err.println("[OPENAI] " + schemaName + " failed: " + e.getMessage());
            return Optional.empty();
        }
    }

    private String call(String model, String developerPrompt, String userPrompt, String schemaName,
                        Map<String, Object> schema, int maxOutputTokens) throws JsonProcessingException {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(properties.getApiKey());

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", model);
        if (isReasoningModel(model)) {
            payload.put("reasoning", Map.of("effort", properties.getReasoningEffort()));
        }
        payload.put("max_output_tokens", maxOutputTokens);
        payload.put("input", List.of(
                Map.of("role", "developer", "content", developerPrompt),
                Map.of("role", "user", "content", userPrompt)
        ));
        payload.put("text", Map.of("format", Map.of(
                "type", "json_schema",
                "name", schemaName,
                "strict", true,
                "schema", schema
        )));

        ResponseEntity<String> response = restTemplate.exchange(
                properties.getBaseUrl() + "/responses",
                HttpMethod.POST,
                new HttpEntity<>(objectMapper.writeValueAsString(payload), headers),
                String.class
        );

        JsonNode root = objectMapper.readTree(response.getBody());
        String status = root.path("status").asText("");
        if (!status.isEmpty() && !"completed".equals(status)) {
            System.err.println("[OPENAI] " + schemaName + " status=" + status
                    + " incomplete_details=" + root.path("incomplete_details"));
        }
        return outputText(root);
    }

    private String outputText(JsonNode root) {
        JsonNode outputText = root.path("output_text");
        if (outputText.isTextual() && !outputText.asText().isBlank()) {
            return outputText.asText();
        }
        for (JsonNode item : root.path("output")) {
            for (JsonNode part : item.path("content")) {
                if ("output_text".equals(part.path("type").asText()) && !part.path("text").asText().isBlank()) {
                    return part.path("text").asText();
                }
            }
        }
        return null;
    }

    /** Only reasoning models (o-series, gpt-5 family) accept the "reasoning" parameter; others return 400. */
    static boolean isReasoningModel(String model) {
        if (model == null) {
            return false;
        }
        String m = model.toLowerCase(Locale.ROOT);
        return m.startsWith("o1") || m.startsWith("o3") || m.startsWith("o4") || m.startsWith("gpt-5");
    }
}
