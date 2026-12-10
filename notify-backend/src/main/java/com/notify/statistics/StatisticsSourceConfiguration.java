package com.notify.statistics;

import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class StatisticsSourceConfiguration {
    @Bean
    StatisticsRepository statisticsRepository(
            @Value("${notify.statistics.source:mock}") String source, Clock clock) {
        return switch (source) {
            case "mock" -> new MockStatisticsRepository(clock);
            case "empty" -> new EmptyStatisticsRepository();
            default -> throw new IllegalArgumentException(
                    "notify.statistics.source must be mock or empty (was: " + source + ")");
        };
    }
}
