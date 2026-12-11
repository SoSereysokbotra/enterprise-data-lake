package com.nexus.datalake.common.logging;

import java.io.IOException;
import java.util.UUID;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.MDC;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Puts a {@code traceId} in the MDC for every request and echoes it in the
 * {@code X-Request-Id} response header. The ECS log format writes MDC entries as
 * top-level JSON fields, so every line of a request can be correlated (§4.7, §12.3).
 *
 * <p>If a tracing bridge already populated {@code traceId}, that value is kept. The
 * previous MDC state is restored after the request, so pooled threads do not leak it.
 *
 * <p>Register it as a bean or {@code FilterRegistrationBean}; the ordering annotation
 * makes it run before the security filter chain.
 */
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class CorrelationIdFilter extends OncePerRequestFilter {

    public static final String TRACE_ID_MDC_KEY = "traceId";

    public static final String RESPONSE_HEADER = "X-Request-Id";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String previous = MDC.get(TRACE_ID_MDC_KEY);
        String traceId = StringUtils.hasText(previous) ? previous : UUID.randomUUID().toString();
        MDC.put(TRACE_ID_MDC_KEY, traceId);
        response.setHeader(RESPONSE_HEADER, traceId);
        try {
            filterChain.doFilter(request, response);
        }
        finally {
            if (previous == null) {
                MDC.remove(TRACE_ID_MDC_KEY);
            }
            else {
                MDC.put(TRACE_ID_MDC_KEY, previous);
            }
        }
    }
}
