package com.nexus.datalake.claims;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

/**
 * Claims Management System (spec §4.5, §4.7): a thin REST API that owns {@code claims_db}
 * (MongoDB). The extraction API ({@code GET /v1/claims}) arrives with M2 (ADR-021).
 *
 * <p>No user store: callers authenticate with API keys only (§13), so Boot's default
 * in-memory user (and its generated password in the log) is switched off.
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class ClaimsServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ClaimsServiceApplication.class, args);
    }
}
