package com.nexus.datalake.payment.config;

import java.util.List;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI metadata. The exported document is diffed against contracts/ in CI (§14), so
 * it must be identical on every run: a fixed relative server URL replaces springdoc's
 * default, which would contain the (random) port of whatever process served it.
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    private static final String API_KEY_SCHEME = "apiKey";

    @Bean
    OpenAPI paymentServiceOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("payment-service API")
                        .version("v1")
                        .description("Payment Management System of Nexus Insurance (payment_db). Lifecycle: "
                                + "PENDING → COMPLETED → REFUNDED, PENDING → FAILED → COMPLETED; other transitions are 409."))
                .servers(List.of(new Server().url("/")))
                .components(new Components().addSecuritySchemes(API_KEY_SCHEME, new SecurityScheme()
                        .type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.HEADER)
                        .name("Authorization")
                        .description("`ApiKey <simulator key>`")))
                .addSecurityItem(new SecurityRequirement().addList(API_KEY_SCHEME));
    }
}
