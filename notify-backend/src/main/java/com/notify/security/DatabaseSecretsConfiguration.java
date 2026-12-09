package com.notify.security;

import java.util.ArrayList;

import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Validates credentials before a connection pool or Flyway can use them. */
@Configuration(proxyBeanMethods = false)
public class DatabaseSecretsConfiguration {

    @Bean
    static BeanPostProcessor requiredDatabaseSecrets() {
        return new BeanPostProcessor() {
            @Override
            public @NonNull Object postProcessAfterInitialization(@NonNull Object bean, @NonNull String beanName) {
                if (bean instanceof JdbcConnectionDetails details) {
                    // Service connections initialize their container reference during bean
                    // initialization. Validate afterwards, before any pool can consume it.
                    var missing = new ArrayList<String>();
                    if (blank(details.getUsername())) missing.add("POSTGRES_USER");
                    if (blank(details.getPassword())) missing.add("POSTGRES_PASSWORD");
                    if (!missing.isEmpty()) {
                        throw new IllegalStateException("Missing required environment variable: "
                                + String.join(", ", missing) + ". Set it before starting Notify.");
                    }
                }
                return bean;
            }
        };
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
