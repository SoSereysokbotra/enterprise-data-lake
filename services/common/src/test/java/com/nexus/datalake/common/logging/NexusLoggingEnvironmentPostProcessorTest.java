package com.nexus.datalake.common.logging;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import org.springframework.boot.SpringApplication;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

class NexusLoggingEnvironmentPostProcessorTest {

    private final NexusLoggingEnvironmentPostProcessor postProcessor = new NexusLoggingEnvironmentPostProcessor();

    @Test
    void enablesElasticCommonSchemaByDefault() {
        MockEnvironment environment = new MockEnvironment();

        this.postProcessor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getProperty("logging.structured.format.console")).isEqualTo("ecs");
    }

    @Test
    void explicitConfigurationWinsOverTheDefault() {
        MockEnvironment environment = new MockEnvironment();
        environment.setProperty("logging.structured.format.console", "logstash");

        this.postProcessor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getProperty("logging.structured.format.console")).isEqualTo("logstash");
    }

    @Test
    void isRegisteredInSpringFactories() throws Exception {
        String factories = new ClassPathResource("META-INF/spring.factories")
                .getContentAsString(StandardCharsets.UTF_8);

        assertThat(factories).contains("org.springframework.boot.env.EnvironmentPostProcessor");
        assertThat(factories).contains(NexusLoggingEnvironmentPostProcessor.class.getName());
    }
}
