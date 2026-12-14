package com.cvoptimizer.cv_backend.interview.service;

import com.cvoptimizer.cv_backend.interview.model.InterviewQuestion;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Loads the questions imported from open-source interview collections (IDs Q1001+).
 * They live in a JSON resource rather than Java code; every entry keeps its source and license
 * (see questions/NOTICE.md).
 */
@Component
public class ImportedQuestionLoader {

    static final String RESOURCE = "questions/imported-questions.json";

    private final ObjectMapper objectMapper;

    public ImportedQuestionLoader(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public record ImportedQuestion(InterviewQuestion question, String sourceName) {}

    public List<ImportedQuestion> load() {
        try (InputStream in = new ClassPathResource(RESOURCE).getInputStream()) {
            List<Entry> entries = objectMapper.readValue(in, new TypeReference<>() {});
            return entries.stream().map(ImportedQuestionLoader::toImported).toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + RESOURCE, e);
        }
    }

    private static ImportedQuestion toImported(Entry e) {
        InterviewQuestion q = new InterviewQuestion(
                e.id(),
                e.text(),
                new LinkedHashSet<>(e.tags()),
                false,
                new LinkedHashSet<>(e.keywords()),
                e.difficulty());
        return new ImportedQuestion(q, e.source().name());
    }

    private record Entry(String id, String sourceId, String text, List<String> tags,
                         String difficulty, List<String> keywords, Source source) {}

    private record Source(String name, String url, String commitSha, String license, String attribution) {}
}
