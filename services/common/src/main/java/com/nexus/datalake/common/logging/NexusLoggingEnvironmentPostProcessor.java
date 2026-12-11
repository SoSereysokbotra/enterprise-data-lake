package com.nexus.datalake.common.logging;

import java.util.Map;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Makes the services log JSON to the console by default, in the Elastic Common Schema
 * format (§4.7, §12.3). ECS keeps the MDC as top-level fields, so a {@code traceId} on a
 * log line stays searchable. Spring Boot derives {@code service.name} from
 * {@code spring.application.name}.
 *
 * <p>The property source is added last, so any explicit {@code logging.*} configuration
 * (application.yml, environment variables) still wins.
 *
 * <p>Registered in {@code META-INF/spring.factories}; every service that depends on
 * {@code common} gets it automatically.
 */
public class NexusLoggingEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String CONSOLE_FORMAT_PROPERTY = "logging.structured.format.console";

    static final String ELASTIC_COMMON_SCHEMA = "ecs";

    private static final Map<String, Object> DEFAULTS = Map.of(
            CONSOLE_FORMAT_PROPERTY, ELASTIC_COMMON_SCHEMA);

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        environment.getPropertySources().addLast(new MapPropertySource("nexus-logging-defaults", DEFAULTS));
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
