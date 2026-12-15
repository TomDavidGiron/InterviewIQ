package com.cvoptimizer.cv_backend.admin;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * How much the site is used, built from saved interview sessions. Counts only: no answers or other personal data.
 * A "visitor" is one browser (its random guest id).
 */
public record UsageStats(
        long interviews,
        long completed,
        long visitors,
        long returningVisitors,
        Window last7Days,
        Window last30Days,
        Instant firstInterview,
        Instant lastInterview,
        List<Day> perDay,
        Today today
) {
    public record Window(long interviews, long visitors) {}

    public record Day(LocalDate day, long interviews, long visitors) {}

    /** Today's use of the daily cost caps (UTC day; a limit of 0 means no cap). */
    public record Today(int interviews, int interviewLimit, int transcriptions, int transcriptionLimit) {}
}
