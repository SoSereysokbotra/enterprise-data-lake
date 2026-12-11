package com.nexus.datalake.common.logging;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void generatesATraceIdAndClearsItAfterTheRequest() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> traceIdInsideRequest = new AtomicReference<>();

        this.filter.doFilter(new MockHttpServletRequest("GET", "/v1/policies"), response, (request, res) -> {
            traceIdInsideRequest.set(MDC.get(CorrelationIdFilter.TRACE_ID_MDC_KEY));
        });

        assertThat(traceIdInsideRequest.get()).isNotBlank();
        assertThat(UUID.fromString(traceIdInsideRequest.get())).isNotNull();
        assertThat(response.getHeader(CorrelationIdFilter.RESPONSE_HEADER)).isEqualTo(traceIdInsideRequest.get());
        assertThat(MDC.get(CorrelationIdFilter.TRACE_ID_MDC_KEY)).isNull();
    }

    @Test
    void keepsAnExistingTraceIdAndRestoresItAfterwards() throws Exception {
        MDC.put(CorrelationIdFilter.TRACE_ID_MDC_KEY, "trace-from-tracing");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> traceIdInsideRequest = new AtomicReference<>();

        this.filter.doFilter(new MockHttpServletRequest("GET", "/v1/claims"), response, (request, res) -> {
            traceIdInsideRequest.set(MDC.get(CorrelationIdFilter.TRACE_ID_MDC_KEY));
        });

        assertThat(traceIdInsideRequest.get()).isEqualTo("trace-from-tracing");
        assertThat(response.getHeader(CorrelationIdFilter.RESPONSE_HEADER)).isEqualTo("trace-from-tracing");
        assertThat(MDC.get(CorrelationIdFilter.TRACE_ID_MDC_KEY)).isEqualTo("trace-from-tracing");
    }
}
