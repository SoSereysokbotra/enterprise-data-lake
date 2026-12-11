package com.nexus.datalake.customer.config;

import com.nexus.datalake.common.security.ApiKeyAccessDeniedHandler;
import com.nexus.datalake.common.security.ApiKeyAuthenticationEntryPoint;
import com.nexus.datalake.common.security.ApiKeyAuthenticationFilter;
import com.nexus.datalake.common.security.ApiKeyProperties;
import com.nexus.datalake.common.security.ApiKeyRole;
import tools.jackson.databind.ObjectMapper;

import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;

/**
 * API-key security (spec §13): the business endpoints need the {@code simulator} key.
 * Health, info and Prometheus metrics, and the OpenAPI docs, are open: they are scraped
 * or read inside the Docker network, and the port is bound to 127.0.0.1 on the host.
 * Everything else is denied.
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, ApiKeyProperties apiKeys, ObjectMapper objectMapper)
            throws Exception {
        ApiKeyAuthenticationEntryPoint entryPoint = new ApiKeyAuthenticationEntryPoint(objectMapper);
        return http
                .csrf(AbstractHttpConfigurer::disable)          // API keys in a header, no cookies
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // Not a bean on purpose: as a bean, Boot would also register it as a servlet filter.
                .addFilterBefore(new ApiKeyAuthenticationFilter(apiKeys, entryPoint), AnonymousAuthenticationFilter.class)
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(new ApiKeyAccessDeniedHandler(objectMapper)))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(EndpointRequest.to("health", "info", "prometheus")).permitAll()
                        .requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/v3/api-docs.yaml", "/swagger-ui/**",
                                "/swagger-ui.html").permitAll()
                        .requestMatchers("/error").permitAll()
                        .requestMatchers("/v1/**").hasRole(ApiKeyRole.SIMULATOR.name())
                        .anyRequest().denyAll())
                .build();
    }
}
