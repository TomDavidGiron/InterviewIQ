package com.cvoptimizer.cv_backend.interview.ai;

import com.cvoptimizer.cv_backend.interview.ai.config.AiEvaluationProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AiEvaluationPropertiesTest {

    @Test
    void reasoningModelsGetTheReasoningParameter() {
        assertThat(AiEvaluationProperties.isReasoningModel("gpt-6-luna")).isTrue();
        assertThat(AiEvaluationProperties.isReasoningModel("gpt-5-mini")).isTrue();
        assertThat(AiEvaluationProperties.isReasoningModel("o4-mini")).isTrue();
    }

    @Test
    void nonReasoningModelsDoNot() {
        assertThat(AiEvaluationProperties.isReasoningModel("gpt-4o")).isFalse();
        assertThat(AiEvaluationProperties.isReasoningModel("gpt-4.1-mini")).isFalse();
        assertThat(AiEvaluationProperties.isReasoningModel(null)).isFalse();
    }

    @Test
    void defaultModelIsTheGpt4oReplacement() {
        AiEvaluationProperties properties = new AiEvaluationProperties();
        assertThat(properties.getModel()).isEqualTo("gpt-6-luna");
        assertThat(properties.supportsReasoningEffort()).isTrue();
    }
}
