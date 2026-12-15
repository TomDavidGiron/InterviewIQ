package com.cvoptimizer.cv_backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Arrays;
import java.util.List;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    @Value("${app.cors.allowed-origins:http://localhost:3000}")
    private String allowedOrigins;

    private final DailyUsageLimits dailyLimits;

    public WebMvcConfig(DailyUsageLimits dailyLimits) {
        this.dailyLimits = dailyLimits;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        List<String> origins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .toList();

        registry.addMapping("/**")
                .allowedOrigins(origins.toArray(String[]::new))
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(false);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // Per-IP rate limit first, so one fast client is stopped before it uses up the daily caps
        registry.addInterceptor(new RateLimitInterceptor())
                .addPathPatterns(
                        "/api/interview/start",
                        "/api/interview/*/answer",
                        "/api/interview/*/summary",
                        "/api/interview/job-specific",
                        "/api/interview/transcribe",
                        "/api/scrape",
                        "/api/scrape/*",
                        "/api/image-upload",
                        "/api/admin/*" // makes guessing the admin token impractical
                );

        // Site-wide daily caps on what costs OpenAI money (see DailyUsageLimits)
        registry.addInterceptor(new DailyLimitInterceptor(dailyLimits, DailyUsageLimits.Kind.INTERVIEW))
                .addPathPatterns("/api/interview/start", "/api/interview/job-specific");
        registry.addInterceptor(new DailyLimitInterceptor(dailyLimits, DailyUsageLimits.Kind.TRANSCRIPTION))
                .addPathPatterns("/api/interview/transcribe");
    }
}
