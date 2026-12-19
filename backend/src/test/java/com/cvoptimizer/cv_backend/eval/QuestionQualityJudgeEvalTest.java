package com.cvoptimizer.cv_backend.eval;

import com.cvoptimizer.cv_backend.interview.ai.config.AiEvaluationProperties;
import com.cvoptimizer.cv_backend.interview.ai.service.OpenAiResponsesClient;
import com.cvoptimizer.cv_backend.interview.dto.JobSpecificInterviewPlan;
import com.cvoptimizer.cv_backend.interview.model.InterviewQuestion;
import com.cvoptimizer.cv_backend.interview.model.QuestionType;
import com.cvoptimizer.cv_backend.interview.service.JobSpecificInterviewPlannerService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.ToIntFunction;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * LLM-as-judge eval for the questions the app prepares for a job-specific interview: each sample
 * posting is planned with the real planner (question bank in Postgres + generated gap questions),
 * and every planned question is graded 1-5 on relevance, depth and specificity.
 */
@EvalSpringTest
class QuestionQualityJudgeEvalTest {

    // Reset when the judge moved from gpt-4o to gpt-6-luna (gpt-4o retires 2027-01-14). gpt-6-luna is the
    // stricter judge: on the same 21 questions (2026-12-19, two runs) it gave relevance 4.05-4.19, depth 2.24-2.43,
    // specificity 3.43-3.62.
    // The thresholds leave a margin for judge variance. They guard against regressions; they are not quality targets.
    private static final double MIN_AVG_RELEVANCE = 3.5;
    private static final double MIN_AVG_DEPTH = 2.0;
    private static final double MIN_AVG_SPECIFICITY = 3.2;
    private static final double MIN_JUDGED_SHARE = 0.9;

    @Autowired private JobSpecificInterviewPlannerService planner;
    @Autowired private OpenAiResponsesClient openAiClient;
    @Autowired private AiEvaluationProperties aiProperties;

    private record Job(String id, String title, String text) {}
    private record JobSet(String description, List<Job> jobs) {}
    private record Graded(Job job, InterviewQuestion question, boolean generated, QuestionQualityJudge.Scores scores) {}

    @BeforeAll
    void requireApiKey() {
        assertThat(System.getenv("OPENAI_API_KEY"))
                .as("The judge eval calls OpenAI: set OPENAI_API_KEY")
                .isNotBlank();
        // One cheap call first, so a bad key fails here instead of once per question
        assertThat(new QuestionQualityJudge(openAiClient, aiProperties.getModel())
                .judge("Backend Engineer (Java, SQL)", "What is a database index?"))
                .as("Probe call to OpenAI failed: check OPENAI_API_KEY (see the [OPENAI] log line above)")
                .isPresent();
    }

    @Test
    void plannedQuestionsMeetQualityThresholds() throws IOException {
        QuestionQualityJudge judge = new QuestionQualityJudge(openAiClient, aiProperties.getModel());

        List<Graded> graded = new ArrayList<>();
        int asked = 0;
        for (Job job : loadJobs()) {
            JobSpecificInterviewPlan plan = planner.buildPlan(job.text(), null);
            assertThat(plan.getSelectedQuestions()).as("questions planned for " + job.id()).isNotEmpty();

            for (InterviewQuestion question : plan.getSelectedQuestions()) {
                asked++;
                boolean generated = question.getId() != null && question.getId().startsWith("generated-");
                Optional<QuestionQualityJudge.Scores> scores = judge.judge(job.text(), asShownToCandidate(question));
                scores.ifPresent(s -> graded.add(new Graded(job, question, generated, s)));
            }
        }

        printReport(graded, asked);

        assertThat((double) graded.size() / asked).as("share of questions the judge graded").isGreaterThanOrEqualTo(MIN_JUDGED_SHARE);
        assertThat(avg(graded, s -> s.relevance())).as("average relevance").isGreaterThanOrEqualTo(MIN_AVG_RELEVANCE);
        assertThat(avg(graded, s -> s.depth())).as("average depth").isGreaterThanOrEqualTo(MIN_AVG_DEPTH);
        assertThat(avg(graded, s -> s.specificity())).as("average specificity").isGreaterThanOrEqualTo(MIN_AVG_SPECIFICITY);
    }

    private List<Job> loadJobs() throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/eval/job-descriptions.json")) {
            assertThat(in).as("eval/job-descriptions.json").isNotNull();
            return new ObjectMapper().readValue(in, JobSet.class).jobs();
        }
    }

    // A multiple-choice question is judged with its options, as the candidate sees it
    private static String asShownToCandidate(InterviewQuestion question) {
        if (question.getType() != QuestionType.MCQ || question.getOptions() == null || question.getOptions().isEmpty()) {
            return question.getText();
        }
        StringBuilder text = new StringBuilder(question.getText()).append("\n(multiple choice)");
        for (int i = 0; i < question.getOptions().size(); i++) {
            text.append("\n").append((char) ('A' + i)).append(") ").append(question.getOptions().get(i));
        }
        return text.toString();
    }

    private void printReport(List<Graded> graded, int asked) {
        StringBuilder out = new StringBuilder();
        out.append("\n=== Question quality (LLM judge, ").append(aiProperties.getModel()).append("): ")
                .append(graded.size()).append(" of ").append(asked).append(" questions graded ===\n");
        out.append(String.format(Locale.ROOT, "%-22s %5s %10s %7s %12s%n", "group", "n", "relevance", "depth", "specificity"));
        row(out, "all", graded);
        for (String jobId : graded.stream().map(g -> g.job().id()).distinct().toList()) {
            row(out, jobId, graded.stream().filter(g -> g.job().id().equals(jobId)).toList());
        }
        row(out, "from question bank", graded.stream().filter(g -> !g.generated()).toList());
        row(out, "generated", graded.stream().filter(Graded::generated).toList());

        out.append("\nPer question (R/D/S):\n");
        for (Graded g : graded) {
            QuestionQualityJudge.Scores s = g.scores();
            out.append(String.format(Locale.ROOT, "  %-15s %d/%d/%d  %s%s%n", g.job().id(), s.relevance(), s.depth(), s.specificity(),
                    (g.generated() ? "[generated] " : "") + (g.question().getType() == QuestionType.MCQ ? "[MCQ] " : ""),
                    shorten(g.question().getText())));
            out.append("                         ").append(s.rationale()).append('\n');
        }
        out.append(String.format(Locale.ROOT, "Thresholds: relevance >= %.1f, depth >= %.1f, specificity >= %.1f%n",
                MIN_AVG_RELEVANCE, MIN_AVG_DEPTH, MIN_AVG_SPECIFICITY));
        System.out.println(out);
    }

    private void row(StringBuilder out, String label, List<Graded> group) {
        if (group.isEmpty()) {
            out.append(String.format(Locale.ROOT, "%-22s %5d %10s %7s %12s%n", label, 0, "-", "-", "-"));
            return;
        }
        out.append(String.format(Locale.ROOT, "%-22s %5d %10.2f %7.2f %12.2f%n", label, group.size(),
                avg(group, s -> s.relevance()), avg(group, s -> s.depth()), avg(group, s -> s.specificity())));
    }

    private static double avg(List<Graded> graded, ToIntFunction<QuestionQualityJudge.Scores> score) {
        return graded.stream().mapToInt(g -> score.applyAsInt(g.scores())).average().orElse(0);
    }

    private static String shorten(String text) {
        String flat = text.replace('\n', ' ');
        return flat.length() <= 110 ? flat : flat.substring(0, 110) + "...";
    }
}
