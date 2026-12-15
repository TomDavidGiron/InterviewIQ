package com.cvoptimizer.cv_backend.interview.service;

import com.cvoptimizer.cv_backend.interview.dto.JobSpecificInterviewPlan;
import com.cvoptimizer.cv_backend.interview.model.InterviewQuestion;
import com.cvoptimizer.cv_backend.interview.persistence.repo.QuestionRepository;
import com.cvoptimizer.cv_backend.service.JobSkillExtractorService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Runs the planner on the real question bank (built-in + expansion + imported), the same set the
 * database is seeded with, to check that a posting gets questions from its own field.
 */
class JobSpecificInterviewPlannerServiceTest {

    // Tags of skills the ML posting asks for (its pipelines run on SQL, Airflow and Docker too)
    private static final Set<String> ML_POSTING_TAGS = Set.of("ml", "deep learning", "statistics",
            "recommender systems", "nlp", "python", "data analytics", "sql", "database", "etl", "airflow",
            "docker", "containers");
    private static final Set<String> BACKEND_TAGS = Set.of("java", "spring", "spring boot", "sql", "postgresql",
            "microservices", "kafka", "rabbitmq", "testing", "junit", "mockito", "rest", "api", "database",
            "jvm", "hibernate", "concurrency");

    private static List<InterviewQuestion> bank;
    private static String mlPosting;
    private static String backendPosting;

    private JobSpecificInterviewPlannerService planner;

    @BeforeAll
    static void loadBankAndPostings() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        bank = new ArrayList<>(new QuestionBankService(mock(QuestionRepository.class), mapper).getBackendJuniorBank());
        bank.addAll(new QuestionBankExpansion().getAll());
        new ImportedQuestionLoader(mapper).load().forEach(imported -> bank.add(imported.question()));

        try (InputStream in = JobSpecificInterviewPlannerServiceTest.class.getResourceAsStream("/eval/job-descriptions.json")) {
            for (JsonNode job : mapper.readTree(in).path("jobs")) {
                switch (job.path("id").asText()) {
                    case "data-ml" -> mlPosting = job.path("text").asText();
                    case "backend-java" -> backendPosting = job.path("text").asText();
                    default -> { }
                }
            }
        }
    }

    private JobSpecificInterviewPlannerService planner() {
        QuestionBankService bankService = mock(QuestionBankService.class);
        when(bankService.getAllFromDatabase()).thenReturn(bank);
        JobSpecificQuestionGeneratorService generator = mock(JobSpecificQuestionGeneratorService.class);
        when(generator.generateGapCoverageQuestions(anyString(), anyString(), anyList())).thenReturn(List.of());
        return new JobSpecificInterviewPlannerService(
                new JobSkillExtractorService(), bankService, new QuestionSelectorService(), generator);
    }

    private static boolean hasAnyTag(InterviewQuestion question, Set<String> tags) {
        return question.getTags() != null && question.getTags().stream()
                .anyMatch(tag -> tag != null && tags.contains(tag.toLowerCase()));
    }

    @Test
    void mlPostingGetsMachineLearningQuestions() {
        JobSpecificInterviewPlannerService planner = planner();
        // Selection shuffles ties, so check many plans rather than one lucky draw
        for (int run = 0; run < 20; run++) {
            JobSpecificInterviewPlan plan = planner.buildPlan(mlPosting, null);
            List<InterviewQuestion> questions = plan.getSelectedQuestions();

            assertThat(questions).hasSize(5);
            assertThat(questions).allMatch(q -> hasAnyTag(q, ML_POSTING_TAGS),
                    "every question tests a skill from the posting");
            // The bank has no ML multiple-choice or code questions, so the 2 format slots go to SQL;
            // the open questions go to the posting's top skills
            assertThat(questions).anyMatch(q -> hasAnyTag(q, Set.of("recommender systems")));
            assertThat(questions.stream().filter(q -> hasAnyTag(q, Set.of("ml", "deep learning"))).count())
                    .as("machine-learning questions")
                    .isGreaterThanOrEqualTo(2);
        }
    }

    @Test
    void backendPostingStillGetsBackendQuestions() {
        JobSpecificInterviewPlannerService planner = planner();
        for (int run = 0; run < 20; run++) {
            List<InterviewQuestion> questions = planner.buildPlan(backendPosting, null).getSelectedQuestions();

            assertThat(questions).hasSize(5);
            assertThat(questions).allMatch(q -> hasAnyTag(q, BACKEND_TAGS));
            assertThat(questions).noneMatch(q -> hasAnyTag(q, Set.of("ml", "deep learning")));
        }
    }

    @Test
    void skillsCoveredThroughTheirTagsAreNotSentToTheGenerator() {
        JobSpecificInterviewPlan plan = planner().buildPlan(mlPosting, null);

        // "Machine Learning" is covered by "ml"-tagged questions, so it is never reported as a gap
        assertThat(plan.getPrioritizedSkills().get(0)).isEqualTo("Machine Learning");
        assertThat(plan.isGeneratedQuestionsUsed()).isFalse();
    }
}
