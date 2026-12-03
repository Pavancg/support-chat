package com.example.supportchat.chat.config;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Back-pressure for message sends: at most N sends are processed at once.
 *
 * Without it, overload made every request wait in a queue for a database connection, so all users waited
 * seconds (measured: p95 above 4 s at 2,000 sends/s) and even the metrics endpoint stopped answering.
 * With it, extra sends wait at most a few milliseconds for a free slot and are otherwise rejected at once
 * with 503 and Retry-After. Accepted sends stay fast, and a retry is safe because sends are idempotent
 * by eventId.
 *
 * Runs after Spring Security (default filter order), so only authenticated sends take a slot.
 */
@Component
public class SendConcurrencyLimiter extends OncePerRequestFilter {

    private static final Pattern SEND = Pattern.compile("^/v1/channels/[^/]+/events/?$");
    private static final String OVERLOADED_BODY = """
            {"type":"about:blank","title":"OVERLOADED","status":503,\
            "detail":"Too many messages are being processed right now. Retry shortly with the same eventId.",\
            "code":"server.overloaded"}""";

    private final boolean enabled;
    private final Duration maxWait;
    private final Semaphore permits;
    private final Counter rejected;

    public SendConcurrencyLimiter(MeterRegistry metrics,
                                  @Value("${chat.backpressure.enabled:true}") boolean enabled,
                                  @Value("${chat.backpressure.max-concurrent-sends:20}") int maxConcurrent,
                                  @Value("${chat.backpressure.max-wait:50ms}") Duration maxWait) {
        this.enabled = enabled;
        this.maxWait = maxWait;
        // Fair: waiting sends get the next free slot in arrival order, which keeps the tail latency even.
        this.permits = new Semaphore(maxConcurrent, true);
        Gauge.builder("chat.send.in_flight", permits, p -> maxConcurrent - p.availablePermits())
                .description("Message sends being processed right now (back-pressure limit: "
                        + maxConcurrent + ")")
                .register(metrics);
        this.rejected = Counter.builder("chat.send.rejected")
                .description("Message sends rejected with 503 because the service was at its limit")
                .register(metrics);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !enabled
                || !"POST".equals(request.getMethod())
                || !SEND.matcher(request.getRequestURI()).matches();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        if (!acquire()) {
            // No per-request log line: under overload, logging every rejection would add to the overload.
            rejected.increment();
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            response.setHeader(HttpHeaders.RETRY_AFTER, "1");
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            response.getWriter().write(OVERLOADED_BODY);
            return;
        }
        try {
            chain.doFilter(request, response);
        } finally {
            permits.release();
        }
    }

    private boolean acquire() {
        try {
            return permits.tryAcquire(maxWait.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
