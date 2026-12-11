package com.nexus.datalake.payment;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

/**
 * Payment Management System (spec §4.4, §4.7): a thin REST API that owns {@code payment_db},
 * the CDC-ingested source.
 *
 * <p>No user store: callers authenticate with API keys only (§13), so Boot's default
 * in-memory user (and its generated password in the log) is switched off.
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class PaymentServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(PaymentServiceApplication.class, args);
    }
}
