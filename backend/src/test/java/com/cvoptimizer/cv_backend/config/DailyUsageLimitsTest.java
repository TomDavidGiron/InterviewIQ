package com.cvoptimizer.cv_backend.config;

import com.cvoptimizer.cv_backend.config.DailyUsageLimits.Kind;
import com.cvoptimizer.cv_backend.config.DailyUsageLimits.Usage;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class DailyUsageLimitsTest {

    /** A clock the test can move forward. */
    private static final class MovableClock extends Clock {
        private Instant now;

        MovableClock(Instant start) { this.now = start; }

        void advance(Duration d) { now = now.plus(d); }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private final MovableClock clock = new MovableClock(Instant.parse("2026-12-15T23:58:00Z"));

    @Test
    void allowsUpToTheCapThenRefuses() {
        DailyUsageLimits limits = new DailyUsageLimits(3, 10, clock);

        assertThat(limits.tryAcquire(Kind.INTERVIEW)).isTrue();
        assertThat(limits.tryAcquire(Kind.INTERVIEW)).isTrue();
        assertThat(limits.tryAcquire(Kind.INTERVIEW)).isTrue();
        assertThat(limits.tryAcquire(Kind.INTERVIEW)).isFalse();
        assertThat(limits.tryAcquire(Kind.INTERVIEW)).isFalse();

        // A refused request is not counted
        assertThat(limits.today().get(Kind.INTERVIEW)).isEqualTo(new Usage(3, 3));
    }

    @Test
    void resetsAtMidnightUtc() {
        DailyUsageLimits limits = new DailyUsageLimits(1, 10, clock);
        assertThat(limits.tryAcquire(Kind.INTERVIEW)).isTrue();
        assertThat(limits.tryAcquire(Kind.INTERVIEW)).isFalse();

        clock.advance(Duration.ofMinutes(3)); // 00:01 the next day

        assertThat(limits.today().get(Kind.INTERVIEW)).isEqualTo(new Usage(0, 1));
        assertThat(limits.tryAcquire(Kind.INTERVIEW)).isTrue();
    }

    @Test
    void interviewsAndTranscriptionsHaveSeparateCaps() {
        DailyUsageLimits limits = new DailyUsageLimits(1, 2, clock);
        assertThat(limits.tryAcquire(Kind.INTERVIEW)).isTrue();
        assertThat(limits.tryAcquire(Kind.INTERVIEW)).isFalse();

        assertThat(limits.tryAcquire(Kind.TRANSCRIPTION)).isTrue();
        assertThat(limits.tryAcquire(Kind.TRANSCRIPTION)).isTrue();
        assertThat(limits.tryAcquire(Kind.TRANSCRIPTION)).isFalse();
    }

    @Test
    void zeroMeansNoCap() {
        DailyUsageLimits limits = new DailyUsageLimits(0, 0, clock);
        for (int i = 0; i < 1_000; i++) {
            assertThat(limits.tryAcquire(Kind.INTERVIEW)).isTrue();
        }
        assertThat(limits.today().get(Kind.INTERVIEW)).isEqualTo(new Usage(1_000, 0));
    }

    @Test
    void interceptorAnswers429WithAMessageOnceTheCapIsReached() throws Exception {
        DailyUsageLimits limits = new DailyUsageLimits(1, 10, clock);
        DailyLimitInterceptor interceptor = new DailyLimitInterceptor(limits, Kind.INTERVIEW);

        MockHttpServletResponse first = new MockHttpServletResponse();
        assertThat(interceptor.preHandle(post(), first, null)).isTrue();

        MockHttpServletResponse second = new MockHttpServletResponse();
        assertThat(interceptor.preHandle(post(), second, null)).isFalse();
        assertThat(second.getStatus()).isEqualTo(429);
        assertThat(second.getContentAsString()).contains(DailyLimitInterceptor.LIMIT_MESSAGE);
    }

    @Test
    void interceptorIgnoresCorsPreflights() throws Exception {
        DailyUsageLimits limits = new DailyUsageLimits(1, 10, clock);
        DailyLimitInterceptor interceptor = new DailyLimitInterceptor(limits, Kind.INTERVIEW);

        for (int i = 0; i < 5; i++) {
            MockHttpServletRequest preflight = new MockHttpServletRequest("OPTIONS", "/api/interview/start");
            assertThat(interceptor.preHandle(preflight, new MockHttpServletResponse(), null)).isTrue();
        }
        assertThat(limits.today().get(Kind.INTERVIEW).used()).isZero();
    }

    private static MockHttpServletRequest post() {
        return new MockHttpServletRequest("POST", "/api/interview/start");
    }
}
