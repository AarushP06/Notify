package com.notify.report;

import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class SearchReportConfiguration {
    @Bean
    @ConditionalOnMissingBean(SearchReportReviewSource.class)
    SearchReportReviewSource unavailableReviews() {
        // NTF-45/46/47/48 are not merged in this checkout. No synthetic production reviews.
        return (ids, subject, start, end) -> new SearchReportReviewSource.ReviewBatch(false, List.of());
    }
}
