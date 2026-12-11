package com.nexus.datalake.claims.config;

import com.nexus.datalake.common.security.ApiKeyProperties;
import com.nexus.datalake.common.security.ApiKeyRole;
import com.nexus.datalake.common.security.ApiKeySecurity;
import tools.jackson.databind.ObjectMapper;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

/**
 * claims-service write endpoints need the {@code simulator} key (spec §13). The M2
 * extraction API will add a read-only rule for the {@code extractor} key. The shared setup
 * (open health/metrics/docs, problem+json 401/403) comes from {@link ApiKeySecurity}.
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, ApiKeyProperties apiKeys, ObjectMapper objectMapper)
            throws Exception {
        return ApiKeySecurity.apply(http, apiKeys, objectMapper)
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/v1/**").hasRole(ApiKeyRole.SIMULATOR.name())
                        .anyRequest().denyAll())
                .build();
    }
}
