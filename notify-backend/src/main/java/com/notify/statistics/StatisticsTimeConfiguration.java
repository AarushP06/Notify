package com.notify.statistics;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class StatisticsTimeConfiguration {
    @Bean
    @ConditionalOnMissingBean(Clock.class)
    Clock statisticsClock(@Value("${notify.timezone:America/Toronto}") String timezone) {
        return Clock.system(ZoneId.of(timezone));
    }
}
