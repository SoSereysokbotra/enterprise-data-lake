package com.nexus.datalake.customer.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class ClockConfig {

    /** All times are UTC (§4.1). A bean, so tests can fix the clock. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
