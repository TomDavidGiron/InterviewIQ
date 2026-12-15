package com.cvoptimizer.cv_backend.service;

import com.cvoptimizer.cv_backend.interview.dto.JobDescriptionAnalysis;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class JobSkillExtractorServiceTest {

    private static final Map<String, String> JOBS = new HashMap<>();

    private final JobSkillExtractorService extractor = new JobSkillExtractorService();

    /** The same three postings the question-quality eval uses. */
    @BeforeAll
    static void loadJobs() throws Exception {
        try (InputStream in = JobSkillExtractorServiceTest.class.getResourceAsStream("/eval/job-descriptions.json")) {
            JsonNode root = new ObjectMapper().readTree(in);
            for (JsonNode job : root.path("jobs")) {
                JOBS.put(job.path("id").asText(), job.path("text").asText());
            }
        }
        assertThat(JOBS).containsKeys("backend-java", "frontend-react", "data-ml");
    }

    @Test
    void mlPostingPutsMachineLearningFirstAndBackendToolsBehind() {
        JobDescriptionAnalysis analysis = extractor.analyzeJobDescription(JOBS.get("data-ml"));

        assertThat(analysis.getRoleHint()).isEqualTo("machine learning engineer");
        assertThat(analysis.getDomainHint()).isEqualTo("machine learning");
        // "Machine Learning Engineer - Recommendations": both title skills lead
        assertThat(analysis.getExtractedSkills().subList(0, 2))
                .containsExactlyInAnyOrder("Machine Learning", "Recommender Systems");
        assertThat(analysis.getMustHaveSkills())
                .contains("Machine Learning", "Recommender Systems", "Deep Learning", "Python", "SQL")
                .doesNotContain("Docker", "Airflow", "dbt", "NLP");
        assertThat(analysis.getExtractedSkills()).contains("Statistics");
        assertThat(analysis.getNiceToHaveSkills()).contains("NLP", "Spark", "dbt");
        // "Nice to have" skills are ranked after everything the job actually needs
        List<String> extracted = analysis.getExtractedSkills();
        assertThat(extracted.indexOf("NLP")).isGreaterThan(extracted.indexOf("Docker"));
    }

    @Test
    void backendPostingKeepsItsBackendSkills() {
        JobDescriptionAnalysis analysis = extractor.analyzeJobDescription(JOBS.get("backend-java"));

        assertThat(analysis.getRoleHint()).isEqualTo("backend engineer");
        assertThat(analysis.getMustHaveSkills())
                .contains("Java", "Spring Boot", "SQL", "Microservices", "Message Queues")
                .doesNotContain("Redis", "AWS");
        assertThat(analysis.getNiceToHaveSkills()).contains("Redis", "AWS");
        assertThat(analysis.getExtractedSkills()).doesNotContain("Machine Learning");
    }

    @Test
    void frontendPostingIsAFrontendRole() {
        JobDescriptionAnalysis analysis = extractor.analyzeJobDescription(JOBS.get("frontend-react"));

        assertThat(analysis.getRoleHint()).isEqualTo("frontend engineer");
        assertThat(analysis.getMustHaveSkills()).contains("React", "JavaScript", "Frontend");
        assertThat(analysis.getExtractedSkills()).doesNotContain("Java", "Machine Learning");
    }

    @Test
    void titleDecidesTheRoleEvenWhenTheBodyMentionsBackend() {
        String posting = """
                Senior Data Scientist
                You will partner with our backend team to ship models.
                Requirements:
                - Python and statistics
                """;
        assertThat(extractor.analyzeJobDescription(posting).getRoleHint()).isEqualTo("data scientist");
    }

    @Test
    void recommendationsInTheBodyIsJustAWord() {
        String posting = """
                Backend Engineer
                You will make recommendations to stakeholders about our Java services.
                """;
        assertThat(extractor.analyzeJobDescription(posting).getExtractedSkills()).doesNotContain("Recommender Systems");
    }

    @Test
    void postingWithoutSectionsRanksByMentions() {
        String posting = "We use Kafka. Our services are Java, Java and more Java, deployed with Docker.";
        JobDescriptionAnalysis analysis = extractor.analyzeJobDescription(posting);

        assertThat(analysis.getExtractedSkills().get(0)).isEqualTo("Java");
        assertThat(analysis.getMustHaveSkills()).containsExactlyInAnyOrder("Java", "Message Queues", "Docker");
        assertThat(analysis.getNiceToHaveSkills()).isEmpty();
    }

    @Test
    void shortSentencesAreNotMistakenForSectionHeadings() {
        String posting = """
                Backend Engineer
                Travel required
                - Go and Kubernetes
                Nice to have:
                - Redis
                """;
        JobDescriptionAnalysis analysis = extractor.analyzeJobDescription(posting);

        // "Travel required" is a heading-like short line, so it starts the requirements list;
        // "Nice to have:" then ends it
        assertThat(analysis.getMustHaveSkills()).contains("Kubernetes");
        assertThat(analysis.getNiceToHaveSkills()).containsExactly("Redis");
    }

    @Test
    void tagsForMapsSkillNamesToQuestionBankTags() {
        assertThat(extractor.tagsFor(List.of("Machine Learning"))).containsExactly("ml");
        assertThat(extractor.tagsFor(List.of("Message Queues"))).containsExactly("kafka", "rabbitmq");
        assertThat(extractor.tagsFor(List.of("Deep Learning", "Node.js")))
                .containsExactly("deep learning", "ml", "node", "javascript");
        // Unknown names (a topic the user typed) pass through as tags
        assertThat(extractor.tagsFor(List.of(" Hibernate "))).containsExactly("hibernate");
    }

    @Test
    void wordsInsideOtherWordsDoNotCount() {
        assertThat(extractor.extractSkills("Strong HTML skills and javascript")).doesNotContain("Machine Learning", "Java");
        assertThat(extractor.extractSkills("Experience with ML models")).contains("Machine Learning");
    }
}
