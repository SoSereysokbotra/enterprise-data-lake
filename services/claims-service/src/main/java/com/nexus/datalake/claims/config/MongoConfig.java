package com.nexus.datalake.claims.config;

import java.time.Clock;
import java.time.Duration;

import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.core.convert.DefaultMongoTypeMapper;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;

@Configuration(proxyBeanMethods = false)
public class MongoConfig {

    /**
     * Millisecond precision, the precision of a BSON date. Replaces the microsecond clock
     * from {@code common}, which would make a filed claim's {@code filed_at} differ between
     * the POST response and every later read.
     */
    @Bean
    Clock clock() {
        return Clock.tick(Clock.systemUTC(), Duration.ofMillis(1));
    }

    /**
     * Stops Spring Data writing a {@code _class} field into every document. The stored
     * documents are the source system's data (§4.5) and land in Bronze unchanged (§5.1), so a
     * Java class name must not leak into them. {@code Claim} is a final record, so no type
     * hint is needed to read it back.
     */
    @Bean
    static BeanPostProcessor noTypeKeyInDocuments() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof MappingMongoConverter converter) {
                    converter.setTypeMapper(new DefaultMongoTypeMapper(null));
                }
                return bean;
            }
        };
    }
}
