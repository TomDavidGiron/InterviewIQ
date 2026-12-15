package com.cvoptimizer.cv_backend.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.HandlerInterceptor;

/** Refuses a POST with 429 once the site-wide daily cap for its kind is reached (see {@link DailyUsageLimits}). */
public class DailyLimitInterceptor implements HandlerInterceptor {

    static final String LIMIT_MESSAGE =
            "The free demo has reached today's limit. Please come back tomorrow.";

    private final DailyUsageLimits limits;
    private final DailyUsageLimits.Kind kind;

    public DailyLimitInterceptor(DailyUsageLimits limits, DailyUsageLimits.Kind kind) {
        this.limits = limits;
        this.kind = kind;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        // Only the POST does the costly work; CORS preflights and other methods are not counted
        if (!"POST".equalsIgnoreCase(request.getMethod()) || limits.tryAcquire(kind)) {
            return true;
        }
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"" + LIMIT_MESSAGE + "\"}");
        return false;
    }
}
