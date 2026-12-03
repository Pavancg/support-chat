package com.example.supportchat.chat.config;

import com.example.supportchat.chat.biz.common.LogContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Accepts an incoming X-Conversation-Id (only if it is a valid UUID) into the logging context,
 * and clears the context after every request so ids never leak into the next request on a reused thread.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Conversation-Id";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        try {
            String incoming = request.getHeader(HEADER);
            if (incoming != null) {
                try {
                    MDC.put(LogContext.CONVERSATION_ID, UUID.fromString(incoming.trim()).toString());
                } catch (IllegalArgumentException ignored) {
                    // not a UUID: ignore it rather than writing caller-controlled text into the logs
                }
            }
            chain.doFilter(request, response);
        } finally {
            MDC.clear();
        }
    }
}
