package com.cvoptimizer.cv_backend.interview.service;

import com.cvoptimizer.cv_backend.interview.model.InterviewQuestion;
import com.cvoptimizer.cv_backend.interview.model.QuestionType;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class QuestionSelectorService {

    // A question that names a term from the posting (e.g. "cross-validation") beats one that only shares a tag
    private static final int POSTING_TERM_WEIGHT = 3;
    private static final int MAX_COUNTED_POSTING_TERMS = 3;

    public List<InterviewQuestion> selectQuestions(Set<String> jobSkills,
                                                   List<InterviewQuestion> bank,
                                                   int n) {
        return selectQuestions(jobSkills, bank, n, Set.of());
    }

    /**
     * @param jobSkills    tags to cover, most important first
     * @param postingTerms phrases found in the job posting; questions whose text uses them rank higher
     */
    public List<InterviewQuestion> selectQuestions(Set<String> jobSkills,
                                                   List<InterviewQuestion> bank,
                                                   int n,
                                                   Set<String> postingTerms) {

        if (bank == null || bank.isEmpty() || n <= 0) {
            return List.of();
        }

        Set<String> safeSkills = normalizeSkills(jobSkills);
        List<Pattern> termPatterns = termPatterns(postingTerms);

        List<InterviewQuestion> shuffled = new ArrayList<>(bank);
        Collections.shuffle(shuffled);

        Map<InterviewQuestion, Integer> scores = new IdentityHashMap<>();
        for (InterviewQuestion q : shuffled) {
            scores.put(q, score(q, safeSkills, termPatterns));
        }

        List<InterviewQuestion> ranked = shuffled.stream()
                .sorted((a, b) -> Integer.compare(scores.get(b), scores.get(a)))
                .collect(Collectors.toList());

        if (ranked.size() <= n) {
            return ranked;
        }

        List<InterviewQuestion> result = new ArrayList<>();
        Set<String> addedKeys = new HashSet<>();
        Set<String> coveredSkills = new HashSet<>();

        // 1) ensure diversity by type — but prefer a skill-matching question of that type
        // over a random one, so type diversity never overrides relevance to the job.
        addIfNotExists(result, addedKeys, pickFirstByType(ranked, QuestionType.MCQ, safeSkills));
        addIfNotExists(result, addedKeys, pickFirstByType(ranked, QuestionType.CODE, safeSkills));

        // update covered skills after forced additions
        for (InterviewQuestion q : result) {
            if (q.getTags() != null) {
                for (String tag : q.getTags()) {
                    if (tag != null && safeSkills.contains(tag.toLowerCase())) {
                        coveredSkills.add(tag.toLowerCase());
                    }
                }
            }
        }

        // 2) try to cover as many different matched skills as possible: a skill that an
        // already-picked question tests does not get a second question here
        for (String skill : safeSkills) {
            if (result.size() >= n) {
                break;
            }
            if (coveredSkills.contains(skill)) {
                continue;
            }

            // The best-scoring question for this skill. "ranked" was shuffled before sorting, so equally
            // good questions take turns and a repeated interview is not identical.
            InterviewQuestion bestForSkill = ranked.stream()
                    .filter(q -> q.getTags() != null && q.getTags().stream()
                            .anyMatch(t -> t != null && t.equalsIgnoreCase(skill)))
                    .filter(q -> !addedKeys.contains(uniqueKey(q)))
                    .findFirst()
                    .orElse(null);

            if (bestForSkill != null) {
                addIfNotExists(result, addedKeys, bestForSkill);
                for (String tag : bestForSkill.getTags()) {
                    if (tag != null && safeSkills.contains(tag.toLowerCase())) {
                        coveredSkills.add(tag.toLowerCase());
                    }
                }
            }
        }

        // 3) fill remaining by score
        for (InterviewQuestion q : ranked) {
            if (result.size() >= n) {
                break;
            }
            addIfNotExists(result, addedKeys, q);
        }

        return result.size() > n ? result.subList(0, n) : result;
    }

    private int score(InterviewQuestion q, Set<String> jobSkills, List<Pattern> termPatterns) {
        if (q == null) {
            return 0;
        }

        int score = 0;

        if (q.isCritical()) {
            score += 2;
        }

        if (q.getTags() != null && jobSkills != null) {
            for (String tag : q.getTags()) {
                if (tag == null) {
                    continue;
                }
                if (jobSkills.contains(tag.toLowerCase())) {
                    score += 5;
                } else if (!jobSkills.isEmpty()) {
                    // Also about something the job does not ask for (e.g. an SQL question on Hibernate)
                    score -= 1;
                }
            }
        }

        if (!termPatterns.isEmpty() && q.getText() != null) {
            String text = q.getText().toLowerCase(Locale.ROOT);
            long termsUsed = termPatterns.stream().filter(p -> p.matcher(text).find()).count();
            score += (int) Math.min(termsUsed, MAX_COUNTED_POSTING_TERMS) * POSTING_TERM_WEIGHT;
        }

        if (q.getType() == QuestionType.CODE) {
            score += 1;
        }

        if (q.getRequiredKeywords() != null && !q.getRequiredKeywords().isEmpty()) {
            score += 1;
        }

        return score;
    }

    private InterviewQuestion pickFirstByType(List<InterviewQuestion> list, QuestionType type, Set<String> jobSkills) {
        // Skills arrive in priority order, so the first skill that has a question of this type wins
        if (jobSkills != null) {
            for (String skill : jobSkills) {
                InterviewQuestion matched = list.stream()
                        .filter(q -> q != null && q.getType() == type)
                        .filter(q -> q.getTags() != null && q.getTags().stream()
                                .anyMatch(t -> t != null && t.equalsIgnoreCase(skill)))
                        .findFirst()
                        .orElse(null);
                if (matched != null) {
                    return matched;
                }
            }
        }

        // No skill-matching question of this type exists — fall back to the top-ranked one
        // of that type so we still get format diversity, just without a relevance guarantee.
        return list.stream()
                .filter(q -> q != null && q.getType() == type)
                .findFirst()
                .orElse(null);
    }

    private void addIfNotExists(List<InterviewQuestion> result,
                                Set<String> addedKeys,
                                InterviewQuestion q) {
        if (q == null) {
            return;
        }

        String key = uniqueKey(q);
        if (addedKeys.add(key)) {
            result.add(q);
        }
    }

    private List<Pattern> termPatterns(Set<String> terms) {
        if (terms == null || terms.isEmpty()) {
            return List.of();
        }
        List<Pattern> patterns = new ArrayList<>();
        for (String term : terms) {
            if (term != null && term.trim().length() >= 3) {
                patterns.add(Pattern.compile("(?<![a-z0-9])" + Pattern.quote(term.trim().toLowerCase(Locale.ROOT))
                        + "(?![a-z0-9])"));
            }
        }
        return patterns;
    }

    private Set<String> normalizeSkills(Set<String> skills) {
        if (skills == null) {
            return Set.of();
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String skill : skills) {
            if (skill != null && !skill.isBlank()) {
                normalized.add(skill.trim().toLowerCase());
            }
        }
        return normalized;
    }

    private String uniqueKey(InterviewQuestion q) {
        if (q.getId() != null && !q.getId().isBlank()) {
            return q.getId();
        }
        return q.getType() + "::" + q.getText();
    }
}