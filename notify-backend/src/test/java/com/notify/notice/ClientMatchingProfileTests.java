package com.notify.notice;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class ClientMatchingProfileTests {
    @ParameterizedTest
    @ValueSource(strings = {"default", "prod", "dev", "test"})
    void sampleCatalogAndMatchingEndpointAreOnlyAvailableInDevelopmentAndTests(String profile) {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().setActiveProfiles(profile);
            context.registerBean(NoticeSearchService.class, () -> mock(NoticeSearchService.class));
            context.register(SyntheticClientCatalog.class, ClientMatchService.class, ClientMatchController.class);
            context.refresh();
            boolean sampleEnvironment = profile.equals("dev") || profile.equals("test");
            assertThat(context.getBeansOfType(SyntheticClientCatalog.class)).hasSize(sampleEnvironment ? 1 : 0);
            assertThat(context.getBeansOfType(ClientMatchService.class)).hasSize(sampleEnvironment ? 1 : 0);
            assertThat(context.getBeansOfType(ClientMatchController.class)).hasSize(sampleEnvironment ? 1 : 0);
        }
    }
}
