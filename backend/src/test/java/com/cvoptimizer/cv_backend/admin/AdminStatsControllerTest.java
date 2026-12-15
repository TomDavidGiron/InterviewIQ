package com.cvoptimizer.cv_backend.admin;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminStatsControllerTest {

    private final UsageStatsService service = mock(UsageStatsService.class);

    private MockMvc mvc(String configuredToken) {
        return MockMvcBuilders.standaloneSetup(new AdminStatsController(service, configuredToken)).build();
    }

    @Test
    void switchedOffWhenNoTokenIsConfigured() throws Exception {
        mvc("").perform(get("/api/admin/stats").header("X-Admin-Token", ""))
                .andExpect(status().isNotFound());
        mvc(null).perform(get("/api/admin/stats").header("X-Admin-Token", "anything"))
                .andExpect(status().isNotFound());
        verify(service, never()).stats();
    }

    @Test
    void missingOrWrongTokenLooksLikeNoEndpoint() throws Exception {
        MockMvc mvc = mvc("s3cret-token");
        mvc.perform(get("/api/admin/stats")).andExpect(status().isNotFound());
        mvc.perform(get("/api/admin/stats").header("X-Admin-Token", "s3cret-tokeN")).andExpect(status().isNotFound());
        mvc.perform(get("/api/admin/stats").header("X-Admin-Token", "s3cret")).andExpect(status().isNotFound());
        verify(service, never()).stats();
    }

    @Test
    void rightTokenReturnsTheStats() throws Exception {
        when(service.stats()).thenReturn(new UsageStats(
                12, 9, 5, 2,
                new UsageStats.Window(4, 3),
                new UsageStats.Window(10, 5),
                Instant.parse("2026-11-01T10:00:00Z"),
                Instant.parse("2026-12-15T09:30:00Z"),
                List.of(new UsageStats.Day(LocalDate.of(2026, 12, 15), 2, 1)),
                new UsageStats.Today(3, 100, 7, 500)));

        mvc("s3cret-token").perform(get("/api/admin/stats").header("X-Admin-Token", "s3cret-token"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.interviews").value(12))
                .andExpect(jsonPath("$.completed").value(9))
                .andExpect(jsonPath("$.visitors").value(5))
                .andExpect(jsonPath("$.returningVisitors").value(2))
                .andExpect(jsonPath("$.last7Days.interviews").value(4))
                .andExpect(jsonPath("$.last30Days.visitors").value(5))
                .andExpect(jsonPath("$.perDay[0].interviews").value(2))
                .andExpect(jsonPath("$.today.interviews").value(3))
                .andExpect(jsonPath("$.today.interviewLimit").value(100));
    }
}
