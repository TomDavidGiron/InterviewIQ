package com.cvoptimizer.cv_backend.admin;

import com.cvoptimizer.cv_backend.TestcontainersConfiguration;
import com.cvoptimizer.cv_backend.config.DailyUsageLimits;
import com.cvoptimizer.cv_backend.interview.persistence.entity.InterviewSessionEntity;
import com.cvoptimizer.cv_backend.interview.persistence.entity.InterviewSessionEntity.SessionStatus;
import com.cvoptimizer.cv_backend.interview.persistence.repo.InterviewSessionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class UsageStatsServiceIntegrationTest {

    @Autowired
    private InterviewSessionRepository sessions;

    @Autowired
    private NamedParameterJdbcTemplate jdbc;

    private final List<String> created = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        sessions.deleteAllById(created);
    }

    @Test
    void countsInterviewsVisitorsAndDaysAndLeavesOutTheOwner() {
        DailyUsageLimits limits = new DailyUsageLimits(100, 500);
        limits.tryAcquire(DailyUsageLimits.Kind.INTERVIEW);
        String alice = "test-alice-" + UUID.randomUUID();
        String bob = "test-bob-" + UUID.randomUUID();
        String owner = "test-owner-" + UUID.randomUUID();
        Instant now = Instant.now();
        UsageStatsService service = new UsageStatsService(jdbc, List.of(owner), limits, Clock.systemDefaultZone());

        // Other tests may leave sessions in the shared database, so compare against the numbers before
        UsageStats before = service.stats();

        save(alice, SessionStatus.PASSED, now.minus(Duration.ofDays(20)));
        save(alice, SessionStatus.FAILED, now.minus(Duration.ofMinutes(5)));
        save(bob, SessionStatus.IN_PROGRESS, now.minus(Duration.ofMinutes(1)));
        save(owner, SessionStatus.PASSED, now.minus(Duration.ofMinutes(2)));
        save(owner, SessionStatus.PASSED, now.minus(Duration.ofMinutes(3)));

        UsageStats after = service.stats();

        assertThat(after.interviews() - before.interviews()).isEqualTo(3);
        assertThat(after.completed() - before.completed()).isEqualTo(2);
        assertThat(after.visitors() - before.visitors()).isEqualTo(2);
        assertThat(after.returningVisitors() - before.returningVisitors()).isEqualTo(1); // alice, not the owner
        assertThat(after.last7Days().interviews() - before.last7Days().interviews()).isEqualTo(2);
        assertThat(after.last7Days().visitors() - before.last7Days().visitors()).isEqualTo(2);
        assertThat(after.last30Days().interviews() - before.last30Days().interviews()).isEqualTo(3);

        assertThat(after.perDay()).hasSize(UsageStatsService.PER_DAY_DAYS);
        assertThat(after.perDay().get(0).day()).isEqualTo(LocalDate.now());
        assertThat(totalPerDay(after) - totalPerDay(before)).isEqualTo(3);
        assertThat(after.lastInterview()).isNotNull();
        assertThat(after.today()).isEqualTo(new UsageStats.Today(1, 100, 0, 500));
    }

    @Test
    void parsesTheExcludeList() {
        assertThat(UsageStatsService.parseIds(null)).isEmpty();
        assertThat(UsageStatsService.parseIds("  ")).isEmpty();
        assertThat(UsageStatsService.parseIds(" a, b ,,a ")).containsExactly("a", "b");
    }

    private static long totalPerDay(UsageStats stats) {
        return stats.perDay().stream().mapToLong(UsageStats.Day::interviews).sum();
    }

    private void save(String userId, SessionStatus status, Instant createdAt) {
        InterviewSessionEntity session = new InterviewSessionEntity(UUID.randomUUID().toString());
        session.setUserId(userId);
        session.setStatus(status);
        session.setCreatedAt(createdAt);
        sessions.save(session);
        created.add(session.getId());
    }
}
