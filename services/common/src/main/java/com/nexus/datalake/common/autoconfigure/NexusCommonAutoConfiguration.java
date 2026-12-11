package com.nexus.datalake.common.autoconfigure;

import java.time.Clock;
import java.time.Duration;

import com.nexus.datalake.common.error.ApiExceptionHandler;
import com.nexus.datalake.common.logging.CorrelationIdFilter;
import com.nexus.datalake.common.security.ApiKeyProperties;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;

/**
 * Registers the shared web building blocks in every servlet service that depends on
 * {@code common}. Without it, they would not be found: services scan their own package
 * ({@code com.nexus.datalake.<service>}), not {@code com.nexus.datalake.common}.
 *
 * <ul>
 * <li>{@link ApiExceptionHandler}: RFC 9457 problem+json for every error</li>
 * <li>{@link CorrelationIdFilter}: a {@code traceId} per request, before Spring Security runs</li>
 * <li>{@link ApiKeyProperties}: bound from {@code nexus.security.api-keys.*}</li>
 * <li>a UTC {@link Clock} (spec §4.1) that ticks in microseconds, so services read the time
 * through a bean tests can fix</li>
 * </ul>
 *
 * <p>Which endpoint needs which API-key role is still decided by each service's own
 * {@code SecurityFilterChain}. Each bean backs off if the service defines its own.
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = Type.SERVLET)
@EnableConfigurationProperties(ApiKeyProperties.class)
public class NexusCommonAutoConfiguration {

    /**
     * Runs before Spring Security's filter chain (order -100), so the {@code traceId} is
     * also on the log lines and the {@code X-Request-Id} header of rejected requests.
     */
    static final int CORRELATION_FILTER_ORDER = Ordered.HIGHEST_PRECEDENCE + 10;

    /**
     * Microsecond precision, the precision of PostgreSQL {@code timestamptz}. A finer clock
     * would make the instant a service returns differ from the one it stored, so a later GET
     * returns a different value. A service on another store overrides this bean.
     */
    static final Duration CLOCK_TICK = Duration.ofNanos(1_000);

    @Bean
    @ConditionalOnMissingBean
    Clock clock() {
        return Clock.tick(Clock.systemUTC(), CLOCK_TICK);
    }

    @Bean
    @ConditionalOnMissingBean
    ApiExceptionHandler apiExceptionHandler() {
        return new ApiExceptionHandler();
    }

    @Bean
    @ConditionalOnMissingBean(CorrelationIdFilter.class)
    FilterRegistrationBean<CorrelationIdFilter> correlationIdFilter() {
        FilterRegistrationBean<CorrelationIdFilter> registration = new FilterRegistrationBean<>(new CorrelationIdFilter());
        registration.setOrder(CORRELATION_FILTER_ORDER);
        return registration;
    }
}
