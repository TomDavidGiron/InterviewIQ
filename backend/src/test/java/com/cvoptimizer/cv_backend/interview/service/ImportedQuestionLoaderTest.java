package com.cvoptimizer.cv_backend.interview.service;

import com.cvoptimizer.cv_backend.interview.model.InterviewQuestion;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class ImportedQuestionLoaderTest {

    private final List<ImportedQuestionLoader.ImportedQuestion> imported =
            new ImportedQuestionLoader(new ObjectMapper()).load();

    @Test
    void loadsAllImportedQuestions() {
        assertThat(imported).hasSize(443);
        assertThat(imported).allSatisfy(i -> assertThat(i.sourceName()).isNotBlank());
    }

    @Test
    void idsAreUniqueAndDoNotCollideWithTheBuiltInBank() {
        Set<String> builtIn = new HashSet<>();
        new QuestionBankService(null, new ObjectMapper()).getBackendJuniorBank().forEach(q -> builtIn.add(q.getId()));
        new QuestionBankExpansion().getAll().forEach(q -> builtIn.add(q.getId()));

        List<String> ids = imported.stream().map(i -> i.question().getId()).toList();
        assertThat(ids).doesNotHaveDuplicates();
        assertThat(ids).doesNotContainAnyElementsOf(builtIn);
    }

    @Test
    void everyQuestionCanBeScored() {
        // Without keywords the evaluator accepts any answer, so each question needs a rubric
        for (ImportedQuestionLoader.ImportedQuestion i : imported) {
            InterviewQuestion q = i.question();
            assertThat(q.getText()).as(q.getId()).isNotBlank();
            assertThat(q.getTags()).as(q.getId()).isNotEmpty();
            assertThat(q.getRequiredKeywords()).as(q.getId()).hasSizeGreaterThanOrEqualTo(2);
            assertThat(q.getDifficulty()).as(q.getId()).isIn("EASY", "MEDIUM", "HARD");
        }
    }

    @Test
    void doesNotRepeatQuestionTextsFromTheBuiltInBank() {
        Set<String> builtInTexts = new QuestionBankExpansion().getAll().stream()
                .map(q -> normalize(q.getText()))
                .collect(Collectors.toSet());
        new QuestionBankService(null, new ObjectMapper()).getBackendJuniorBank()
                .forEach(q -> builtInTexts.add(normalize(q.getText())));

        assertThat(imported).noneSatisfy(i ->
                assertThat(builtInTexts).contains(normalize(i.question().getText())));
    }

    private static String normalize(String text) {
        return text.toLowerCase().replaceAll("[^a-z0-9]+", " ").trim();
    }
}
