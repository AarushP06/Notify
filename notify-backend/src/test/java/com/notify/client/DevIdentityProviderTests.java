package com.notify.client;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/** The fake identity provider must only exist in the dev profile, and only when switched on. */
class DevIdentityProviderTests {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(DevIdentityProvider.class);

    @Test
    void activeWithDevProfileAndPropertyAndReturnsUniqueSubjects() {
        runner.withPropertyValues("spring.profiles.active=dev", "notify.dev-identity-provider.enabled=true")
                .run(context -> {
                    var provider = context.getBean(DevIdentityProvider.class);
                    String first = provider.createUser("a@example.test", "Secret123", "A", "B");
                    String second = provider.createUser("a@example.test", "Secret123", "A", "B");
                    assertThat(first).startsWith("auth0|dev-");
                    assertThat(second).startsWith("auth0|dev-").isNotEqualTo(first);
                });
    }

    @Test
    void absentWithoutTheProperty() {
        runner.withPropertyValues("spring.profiles.active=dev")
                .run(context -> assertThat(context).doesNotHaveBean(DevIdentityProvider.class));
    }

    @Test
    void absentOutsideTheDevProfile() {
        runner.withPropertyValues("notify.dev-identity-provider.enabled=true")
                .run(context -> assertThat(context).doesNotHaveBean(DevIdentityProvider.class));
    }
}
