package com.cvoptimizer.cv_backend.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.Map;

/**
 * Site-wide daily caps on the actions that cost OpenAI money, so the bill has a ceiling whoever uses the site.
 * An interview costs about $0.05-0.10 (answer grading, reranking, the final summary) and the backend refuses
 * answers to a finished interview, so capping new interviews caps nearly all of it. Transcription can be called
 * without an interview, so it has its own cap.
 *
 * Counters are kept in memory and reset at midnight UTC; a redeploy also resets them (the per-IP rate limit
 * still applies). A limit of 0 or less turns that cap off.
 */
@Component
public class DailyUsageLimits {

    public enum Kind { INTERVIEW, TRANSCRIPTION }

    public record Usage(int used, int limit) {}

    private final Map<Kind, Integer> limits = new EnumMap<>(Kind.class);
    private final Map<Kind, Integer> used = new EnumMap<>(Kind.class);
    private final Clock clock;
    private LocalDate day;

    @Autowired
    public DailyUsageLimits(@Value("${app.limits.daily-interviews:100}") int interviewLimit,
                            @Value("${app.limits.daily-transcriptions:500}") int transcriptionLimit) {
        this(interviewLimit, transcriptionLimit, Clock.systemUTC());
    }

    DailyUsageLimits(int interviewLimit, int transcriptionLimit, Clock clock) {
        this.limits.put(Kind.INTERVIEW, interviewLimit);
        this.limits.put(Kind.TRANSCRIPTION, transcriptionLimit);
        this.clock = clock;
        this.day = currentDay();
    }

    /** Counts one use and returns true, or returns false (counting nothing) when today's cap is reached. */
    public synchronized boolean tryAcquire(Kind kind) {
        rollOverIfNewDay();
        int limit = limits.get(kind);
        int count = used.getOrDefault(kind, 0);
        if (limit > 0 && count >= limit) {
            return false;
        }
        used.put(kind, count + 1);
        return true;
    }

    public synchronized Map<Kind, Usage> today() {
        rollOverIfNewDay();
        Map<Kind, Usage> snapshot = new EnumMap<>(Kind.class);
        for (Kind kind : Kind.values()) {
            snapshot.put(kind, new Usage(used.getOrDefault(kind, 0), limits.get(kind)));
        }
        return snapshot;
    }

    private void rollOverIfNewDay() {
        LocalDate now = currentDay();
        if (!now.equals(day)) {
            day = now;
            used.clear();
        }
    }

    private LocalDate currentDay() {
        return LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
