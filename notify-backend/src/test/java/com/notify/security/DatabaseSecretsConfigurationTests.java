package com.notify.security;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import com.notify.NotifyBackendApplication;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ExtendWith(OutputCaptureExtension.class)
class DatabaseSecretsConfigurationTests {

    static Stream<Arguments> missingCredentials() {
        return Stream.of("POSTGRES_USER", "POSTGRES_PASSWORD")
                .flatMap(name -> Stream.of(null, "", " \t ")
                        .map(value -> Arguments.of(name, value)));
    }

    @ParameterizedTest(name = "startup rejects missing or blank {0}, case {index}")
    @MethodSource("missingCredentials")
    void applicationStopsAndNamesMissingVariable(String variable, String value, CapturedOutput output) {
        String generated = UUID.randomUUID().toString();
        Map<String, Object> variables = new HashMap<>(Map.of(
                "POSTGRES_USER", generated, "POSTGRES_PASSWORD", generated, "SERVER_PORT", "0"));
        if (value == null) variables.remove(variable);
        else variables.put(variable, value);

        // Isolate the test from the developer's environment and JVM properties.
        var environment = new StandardEnvironment();
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().addFirst(new SystemEnvironmentPropertySource("test-environment", variables));

        var application = new SpringApplication(NotifyBackendApplication.class);
        application.setEnvironment(environment);
        application.setRegisterShutdownHook(false);
        application.setDefaultProperties(Map.of("spring.main.banner-mode", "off",
                "logging.exception-conversion-word", "%nopex"));

        assertThatThrownBy(application::run)
                .hasStackTraceContaining("Missing required environment variable: " + variable);
        assertThat(output.getAll().contains(generated)).as("startup must not disclose credentials").isFalse();
        assertThat(output.getAll()).doesNotContain("Starting migration");
        assertThat(output.getAll().contains(" - Starting...")).as("pool never attempts a connection").isFalse();
    }

    @Test
    void suppliedEnvironmentCredentialsAllowPoolCreation() {
        String generated = UUID.randomUUID().toString();
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class))
                .withUserConfiguration(DatabaseSecretsConfiguration.class)
                .withPropertyValues("POSTGRES_USER=" + generated, "POSTGRES_PASSWORD=" + generated,
                        "spring.datasource.url=jdbc:postgresql://localhost:5432/notify",
                        "spring.datasource.username=${POSTGRES_USER:}",
                        "spring.datasource.password=${POSTGRES_PASSWORD:}")
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(javax.sql.DataSource.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"default", "dev", "prod"})
    void disabledOptionalAuth0NeedsNoClientSecretInAnyProfile(String profile) {
        String generated = UUID.randomUUID().toString();
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class))
                .withUserConfiguration(DatabaseSecretsConfiguration.class)
                .withPropertyValues("spring.profiles.active=" + profile,
                        "spring.datasource.url=jdbc:postgresql://localhost:5432/notify",
                        "spring.datasource.username=" + generated, "spring.datasource.password=" + generated)
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void publicAuth0ConfigurationDoesNotRequireAnUnusedConfidentialCredential() {
        String generated = UUID.randomUUID().toString();
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class))
                .withUserConfiguration(DatabaseSecretsConfiguration.class)
                .withPropertyValues("spring.datasource.url=jdbc:postgresql://localhost:5432/notify",
                        "spring.datasource.username=" + generated, "spring.datasource.password=" + generated,
                        "notify.auth0.domain=tenant.example.invalid", "notify.auth0.client-id=public-spa-id")
                .run(context -> assertThat(context).hasNotFailed());
    }
}
