package com.nexus.datalake.common.autoconfigure;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import com.nexus.datalake.common.error.ApiExceptionHandler;
import com.nexus.datalake.common.logging.CorrelationIdFilter;
import com.nexus.datalake.common.security.ApiKeyProperties;
import com.nexus.datalake.common.security.ApiKeyRole;
import org.junit.jupiter.api.Test;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;

import static org.assertj.core.api.Assertions.assertThat;

class NexusCommonAutoConfigurationTest {

    private final WebApplicationContextRunner webRunner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(NexusCommonAutoConfiguration.class));

    @Test
    void isRegisteredAsAnAutoConfiguration() throws Exception {
        ClassPathResource imports = new ClassPathResource(
                "META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports");
        List<String> lines = List.of(imports.getContentAsString(StandardCharsets.UTF_8).split("\\R"));
        assertThat(lines).contains(NexusCommonAutoConfiguration.class.getName());
    }

    @Test
    void registersSharedWebBeansInAServletApplication() {
        this.webRunner.run(context -> {
            assertThat(context).hasSingleBean(ApiExceptionHandler.class);
            assertThat(context).hasSingleBean(ApiKeyProperties.class);
            assertThat(context.getBean(Clock.class).getZone()).isEqualTo(ZoneOffset.UTC);
            @SuppressWarnings("unchecked")
            FilterRegistrationBean<CorrelationIdFilter> registration = context.getBean(FilterRegistrationBean.class);
            assertThat(registration.getFilter()).isInstanceOf(CorrelationIdFilter.class);
            // Before Spring Security's filter chain, which runs at order -100.
            assertThat(registration.getOrder()).isLessThan(-100);
        });
    }

    @Test
    void clockTicksInMicrosecondsLikePostgresTimestamps() {
        this.webRunner.run(context -> {
            Clock clock = context.getBean(Clock.class);
            for (int i = 0; i < 1_000; i++) {
                assertThat(Instant.now(clock).getNano() % 1_000).isZero();
            }
        });
    }

    @Test
    void bindsApiKeysFromProperties() {
        this.webRunner.withPropertyValues("nexus.security.api-keys.simulator=sim-key",
                "nexus.security.api-keys.extractor=ext-key").run(context -> {
                    ApiKeyProperties properties = context.getBean(ApiKeyProperties.class);
                    assertThat(properties.roleFor("sim-key")).contains(ApiKeyRole.SIMULATOR);
                    assertThat(properties.roleFor("ext-key")).contains(ApiKeyRole.EXTRACTOR);
                    assertThat(properties.roleFor("admin-key")).isEmpty();
                });
    }

    @Test
    void backsOffWhenTheServiceDefinesItsOwnBeans() {
        this.webRunner.withUserConfiguration(CustomBeans.class).run(context -> {
            assertThat(context).hasSingleBean(ApiExceptionHandler.class);
            assertThat(context.getBean(ApiExceptionHandler.class)).isSameAs(CustomBeans.HANDLER);
            assertThat(context.getBean(Clock.class)).isSameAs(CustomBeans.CLOCK);
            assertThat(context).doesNotHaveBean(FilterRegistrationBean.class);
        });
    }

    @Test
    void doesNothingOutsideAWebApplication() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(NexusCommonAutoConfiguration.class))
                .run(context -> {
                    assertThat(context).doesNotHaveBean(ApiExceptionHandler.class);
                    assertThat(context).doesNotHaveBean(FilterRegistrationBean.class);
                });
    }

    @Configuration(proxyBeanMethods = false)
    static class CustomBeans {

        static final ApiExceptionHandler HANDLER = new ApiExceptionHandler();
        static final Clock CLOCK = Clock.systemUTC();

        @Bean
        Clock customClock() {
            return CLOCK;
        }

        @Bean
        ApiExceptionHandler customHandler() {
            return HANDLER;
        }

        @Bean
        CorrelationIdFilter customCorrelationIdFilter() {
            return new CorrelationIdFilter();
        }
    }
}
