package com.cvoptimizer.cv_backend.admin;

import com.cvoptimizer.cv_backend.config.DailyUsageLimits;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Aggregates interview_session rows into usage numbers. Everything is counted in SQL; no rows are loaded.
 * Sessions from the guest ids in app.admin.exclude-user-ids (the owner's own browsers) are left out.
 */
@Service
public class UsageStatsService {

    static final int PER_DAY_DAYS = 30;

    private final NamedParameterJdbcTemplate jdbc;
    private final List<String> excludedUserIds;
    private final DailyUsageLimits dailyLimits;
    private final Clock clock;

    @Autowired
    public UsageStatsService(NamedParameterJdbcTemplate jdbc,
                             @Value("${app.admin.exclude-user-ids:}") String excludedUserIds,
                             DailyUsageLimits dailyLimits) {
        this(jdbc, parseIds(excludedUserIds), dailyLimits, Clock.systemDefaultZone());
    }

    UsageStatsService(NamedParameterJdbcTemplate jdbc, List<String> excludedUserIds,
                      DailyUsageLimits dailyLimits, Clock clock) {
        this.jdbc = jdbc;
        this.excludedUserIds = List.copyOf(excludedUserIds);
        this.dailyLimits = dailyLimits;
        this.clock = clock;
    }

    public UsageStats stats() {
        Instant now = clock.instant();
        LocalDate today = LocalDate.now(clock);
        LocalDate firstDay = today.minusDays(PER_DAY_DAYS - 1);

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("since7", Timestamp.from(now.minus(Duration.ofDays(7))))
                .addValue("since30", Timestamp.from(now.minus(Duration.ofDays(30))))
                .addValue("firstDay", Timestamp.from(firstDay.atStartOfDay(clock.getZone()).toInstant()))
                .addValue("excluded", excludedUserIds);
        String notExcluded = excludedUserIds.isEmpty() ? "" : " AND user_id NOT IN (:excluded)";

        Map<String, Object> totals = jdbc.queryForMap("""
                SELECT count(*)                                                   AS interviews,
                       count(*) FILTER (WHERE status IN ('PASSED', 'FAILED'))     AS completed,
                       count(DISTINCT user_id)                                    AS visitors,
                       count(*) FILTER (WHERE created_at >= :since7)              AS interviews7,
                       count(DISTINCT user_id) FILTER (WHERE created_at >= :since7)  AS visitors7,
                       count(*) FILTER (WHERE created_at >= :since30)             AS interviews30,
                       count(DISTINCT user_id) FILTER (WHERE created_at >= :since30) AS visitors30,
                       min(created_at)                                            AS first_at,
                       max(created_at)                                            AS last_at
                FROM interview_session
                WHERE TRUE""" + notExcluded, params);

        Long returning = jdbc.queryForObject("""
                SELECT count(*) FROM (
                    SELECT user_id FROM interview_session
                    WHERE TRUE""" + notExcluded + """

                    GROUP BY user_id
                    HAVING count(*) > 1
                ) AS repeat_visitors""", params, Long.class);

        Map<LocalDate, UsageStats.Day> byDay = new HashMap<>();
        jdbc.query("""
                SELECT CAST(created_at AS date) AS day, count(*) AS interviews, count(DISTINCT user_id) AS visitors
                FROM interview_session
                WHERE created_at >= :firstDay""" + notExcluded + """

                GROUP BY CAST(created_at AS date)""", params, rs -> {
            LocalDate day = rs.getDate("day").toLocalDate();
            byDay.put(day, new UsageStats.Day(day, rs.getLong("interviews"), rs.getLong("visitors")));
        });

        // Most recent day first, with the quiet days included as zeros
        List<UsageStats.Day> perDay = new ArrayList<>(PER_DAY_DAYS);
        for (LocalDate day = today; !day.isBefore(firstDay); day = day.minusDays(1)) {
            perDay.add(byDay.getOrDefault(day, new UsageStats.Day(day, 0, 0)));
        }

        return new UsageStats(
                count(totals, "interviews"),
                count(totals, "completed"),
                count(totals, "visitors"),
                returning == null ? 0 : returning,
                new UsageStats.Window(count(totals, "interviews7"), count(totals, "visitors7")),
                new UsageStats.Window(count(totals, "interviews30"), count(totals, "visitors30")),
                instant(totals.get("first_at")),
                instant(totals.get("last_at")),
                perDay,
                today());
    }

    private UsageStats.Today today() {
        Map<DailyUsageLimits.Kind, DailyUsageLimits.Usage> usage = dailyLimits.today();
        DailyUsageLimits.Usage interviews = usage.get(DailyUsageLimits.Kind.INTERVIEW);
        DailyUsageLimits.Usage transcriptions = usage.get(DailyUsageLimits.Kind.TRANSCRIPTION);
        return new UsageStats.Today(interviews.used(), interviews.limit(), transcriptions.used(), transcriptions.limit());
    }

    static List<String> parseIds(String csv) {
        if (csv == null || csv.isBlank()) return List.of();
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .toList();
    }

    private static long count(Map<String, Object> row, String column) {
        Object value = row.get(column);
        return value == null ? 0 : ((Number) value).longValue();
    }

    private static Instant instant(Object value) {
        return value instanceof Timestamp ts ? ts.toInstant() : null;
    }
}
