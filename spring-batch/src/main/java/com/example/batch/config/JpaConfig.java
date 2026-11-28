package com.example.batch.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/**
 * Turns on {@code @CreatedDate} / {@code @LastModifiedDate} handling for entities annotated with
 * {@code @EntityListeners(AuditingEntityListener.class)}.
 */
@Configuration(proxyBeanMethods = false)
@EnableJpaAuditing
public class JpaConfig {
}
