package com.example.supportchat.chat.config;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.servlet.FilterChain;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class SendConcurrencyLimiterTest {

    private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();
    // Limit of 1 and no waiting, so a second send during the first one is rejected at once.
    private final SendConcurrencyLimiter limiter =
            new SendConcurrencyLimiter(metrics, true, 1, Duration.ZERO);

    @Test
    void sendBeyondTheLimitGets503WithRetryAfter() throws Exception {
        MockHttpServletResponse second = new MockHttpServletResponse();
        // While the first send holds the only slot, a second send arrives.
        FilterChain firstSendInProgress = (req, res) ->
                limiter.doFilter(send(), second, new MockFilterChain());

        MockHttpServletResponse first = new MockHttpServletResponse();
        limiter.doFilter(send(), first, firstSendInProgress);

        assertThat(first.getStatus()).isEqualTo(200);
        assertThat(second.getStatus()).isEqualTo(503);
        assertThat(second.getHeader("Retry-After")).isEqualTo("1");
        assertThat(second.getContentAsString()).contains("server.overloaded");
        assertThat(metrics.counter("chat.send.rejected").count()).isEqualTo(1.0);
    }

    @Test
    void slotIsFreedAfterEachSend() throws Exception {
        for (int i = 0; i < 3; i++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            limiter.doFilter(send(), response, new MockFilterChain());
            assertThat(response.getStatus()).isEqualTo(200);
        }
        assertThat(metrics.get("chat.send.in_flight").gauge().value()).isZero();
    }

    @Test
    void readingHistoryIsNotLimited() throws Exception {
        MockHttpServletResponse second = new MockHttpServletResponse();
        FilterChain firstSendInProgress = (req, res) -> {
            MockHttpServletRequest history = new MockHttpServletRequest("GET", "/v1/channels/7/events");
            limiter.doFilter(history, second, new MockFilterChain());
        };

        limiter.doFilter(send(), new MockHttpServletResponse(), firstSendInProgress);

        assertThat(second.getStatus()).isEqualTo(200);
    }

    private static MockHttpServletRequest send() {
        return new MockHttpServletRequest("POST", "/v1/channels/7/events");
    }
}
