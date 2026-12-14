package com.cvoptimizer.cv_backend.eval;

import com.cvoptimizer.cv_backend.interview.ai.service.OpenAiResponsesClient;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * LLM-as-judge for interview questions: grades one question for one job posting on relevance,
 * depth and specificity (1-5 each), with anchored rubrics so the scores stay comparable between runs.
 */
public class QuestionQualityJudge {

    public record Scores(int relevance, int depth, int specificity, String rationale) {}

    private static final String DEVELOPER_PROMPT = """
            You are a senior engineering interviewer reviewing the question set an AI interview coach
            prepared for a candidate applying to the job below. Grade ONE question on three criteria,
            each an integer from 1 to 5. Use the anchors; do not reward length.

            relevance - does the question test a skill this job actually needs?
              1 unrelated to the job; 3 related area but not a stated requirement; 5 tests a core requirement of the posting
            depth - does a good answer require real understanding rather than recall?
              1 a definition or yes/no; 3 explain how or why something works; 5 trade-offs, failure modes or design reasoning
            specificity - is the question concrete and answerable?
              1 vague or generic (could be asked about any technology); 3 names a concrete concept but is broad;
              5 a precise concept, scenario or constraint with a clear standard for a good answer

            Give a one-sentence rationale that names the weakest criterion.
            """;

    private final OpenAiResponsesClient client;
    private final String model;

    public QuestionQualityJudge(OpenAiResponsesClient client, String model) {
        this.client = client;
        this.model = model;
    }

    public Optional<Scores> judge(String jobPosting, String question) {
        String userPrompt = "Job posting:\n" + jobPosting + "\n\nInterview question to grade:\n" + question;
        return client.requestJson(model, DEVELOPER_PROMPT, userPrompt, "question_quality_grade", schema(), 300)
                .map(this::toScores);
    }

    private Scores toScores(JsonNode node) {
        return new Scores(
                clamp(node.path("relevance").asInt()),
                clamp(node.path("depth").asInt()),
                clamp(node.path("specificity").asInt()),
                node.path("rationale").asText(""));
    }

    private static int clamp(int score) {
        return Math.max(1, Math.min(5, score));
    }

    private static Map<String, Object> schema() {
        Map<String, Object> score = Map.of("type", "integer", "enum", List.of(1, 2, 3, 4, 5));
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("relevance", score);
        properties.put("depth", score);
        properties.put("specificity", score);
        properties.put("rationale", Map.of("type", "string"));

        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("additionalProperties", false);
        schema.put("properties", properties);
        schema.put("required", List.of("relevance", "depth", "specificity", "rationale"));
        return schema;
    }
}
