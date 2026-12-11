package com.nexus.datalake.customer;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

/**
 * Customer Management System (spec §4.2, §4.7): a thin REST API that owns {@code crm_db}.
 *
 * <p>No user store: callers authenticate with API keys only (§13), so Boot's default
 * in-memory user (and its generated password in the log) is switched off.
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class CustomerServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(CustomerServiceApplication.class, args);
    }
}
