package com.cvoptimizer.cv_backend.admin;

import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Private usage numbers for the site owner. Switched off unless app.admin.token (env ADMIN_TOKEN) is set.
 * A missing or wrong X-Admin-Token gets the same 404 as a switched-off endpoint, so the endpoint does not
 * reveal that it exists. Hidden from the public API docs.
 */
@Hidden
@RestController
@RequestMapping("/api/admin")
public class AdminStatsController {

    static final String TOKEN_HEADER = "X-Admin-Token";

    private final UsageStatsService usageStats;
    private final byte[] tokenHash;

    public AdminStatsController(UsageStatsService usageStats, @Value("${app.admin.token:}") String token) {
        this.usageStats = usageStats;
        this.tokenHash = token == null || token.isBlank() ? null : sha256(token.trim());
    }

    @GetMapping("/stats")
    public ResponseEntity<UsageStats> stats(@RequestHeader(value = TOKEN_HEADER, required = false) String token) {
        if (!authorized(token)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(usageStats.stats());
    }

    private boolean authorized(String token) {
        if (tokenHash == null || token == null || token.isBlank()) return false;
        // Comparing fixed-length hashes with MessageDigest.isEqual takes the same time however much of the token matches
        return MessageDigest.isEqual(tokenHash, sha256(token.trim()));
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }
}
