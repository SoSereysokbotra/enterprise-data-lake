package com.nexus.datalake.common.security;

import org.junit.jupiter.api.Test;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class ApiKeyPropertiesBindingTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(PropertiesConfiguration.class);

    @Test
    void bindsOneKeyPerRoleFromConfiguration() {
        this.contextRunner
                .withPropertyValues(
                        "nexus.security.api-keys.simulator=simulator-key",
                        "nexus.security.api-keys.extractor=extractor-key",
                        "nexus.security.api-keys.admin=admin-key")
                .run(context -> {
                    ApiKeyProperties properties = context.getBean(ApiKeyProperties.class);
                    assertThat(properties.roleFor("simulator-key")).contains(ApiKeyRole.SIMULATOR);
                    assertThat(properties.roleFor("extractor-key")).contains(ApiKeyRole.EXTRACTOR);
                    assertThat(properties.roleFor("admin-key")).contains(ApiKeyRole.ADMIN);
                });
    }

    @Test
    void bindsAnEmptyConfigurationWithoutFailing() {
        this.contextRunner.run(context -> {
            ApiKeyProperties properties = context.getBean(ApiKeyProperties.class);
            assertThat(properties.roleFor("extractor-key")).isEmpty();
        });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(ApiKeyProperties.class)
    static class PropertiesConfiguration {
    }
}
