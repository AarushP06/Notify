package com.notify.security;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.io.ByteArrayOutputStream;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;

/** Real main-process launches: no mocks, personal dotenv files or skipped database tests. */
@Testcontainers
class RequiredEnvironmentStartupTests {
    private static final Pattern SERVER_STARTED = Pattern.compile("Tomcat started on port ([0-9]+)");

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
            .withPassword(UUID.randomUUID().toString());

    @TempDir
    Path directory;

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", " \t "})
    void processExitsUnsuccessfullyBeforeDatabaseInitialization(String password) throws Exception {
        String marker = "ntf5-" + UUID.randomUUID();
        var builder = builder();
        builder.environment().put("POSTGRES_USER", marker);
        if (password != null) builder.environment().put("POSTGRES_PASSWORD", password);
        try (var application = launch(builder)) {
            Process process = application.process();
            assertThat(process.waitFor(30, TimeUnit.SECONDS)).isTrue();
            assertThat(process.exitValue()).isNotZero();
            application.reader().join(5000);
            String output = application.output();
            assertThat(output).contains("Missing required environment variable: POSTGRES_PASSWORD.")
                    .doesNotContain("HikariPool-1 - Starting", "Migrating schema", marker);
        }
    }

    @Test
    void multipleMissingVariablesAreNamedByTheRealProcess() throws Exception {
        try (var application = launch(builder())) {
            Process process = application.process();
            assertThat(process.waitFor(30, TimeUnit.SECONDS)).isTrue();
            assertThat(process.exitValue()).isNotZero();
            application.reader().join(5000);
            assertThat(application.output())
                    .contains("Missing required environment variable: POSTGRES_USER, POSTGRES_PASSWORD.");
        }
    }

    @Test
    void devToolsLaunchAlsoExitsUnsuccessfullyWhenASecretIsMissing() throws Exception {
        var builder = builder();
        builder.command().remove("-Dspring.devtools.restart.enabled=false");
        builder.command().remove("--spring.devtools.restart.enabled=false");
        builder.environment().put("POSTGRES_USER", "isolated-test-user");
        try (var application = launch(builder)) {
            assertThat(application.process().waitFor(30, TimeUnit.SECONDS)).isTrue();
            assertThat(application.process().exitValue()).isEqualTo(1);
            application.reader().join(5000);
            assertThat(application.output())
                    .contains("restartedMain", "Missing required environment variable: POSTGRES_PASSWORD.");
        }
    }

    @Test
    void validSecretsStartTheRealApplicationAndDatabaseWithoutAuth0() throws Exception {
        var builder = builder();
        builder.environment().putAll(Map.of("POSTGRES_USER", POSTGRES.getUsername(),
                "POSTGRES_PASSWORD", POSTGRES.getPassword(), "POSTGRES_DB", POSTGRES.getDatabaseName(),
                "DB_HOST", POSTGRES.getHost(), "DB_PORT", POSTGRES.getFirstMappedPort().toString()));
        try (var application = launch(builder);
             var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build()) {
            // Port zero prevents interference with the developer's running backend.
            int port = application.readyPort().get(45, TimeUnit.SECONDS);
            var response = client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/status"))
                    .timeout(Duration.ofSeconds(5)).GET().build(), HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).isEqualTo("{\"application\":\"UP\",\"database\":\"UP\"}");
            assertThat(application.output().contains(POSTGRES.getPassword()))
                    .as("generated database secret absent from startup log").isFalse();
        }
    }

    private ProcessBuilder builder() {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        // The test classpath includes DevTools; disable its restart launcher so
        // this process has the same exit semantics as the packaged production JAR.
        var builder = new ProcessBuilder(java, "-Dspring.devtools.restart.enabled=false", "-cp",
                System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")),
                "com.notify.NotifyBackendApplication", "--server.port=0",
                "--spring.main.banner-mode=off", "--spring.devtools.restart.enabled=false");
        builder.directory(directory.toFile()).redirectErrorStream(true);
        builder.environment().keySet().removeIf(name -> name.startsWith("POSTGRES_")
                || name.startsWith("DB_") || name.startsWith("AUTH0_") || name.startsWith("SPRING_")
                || name.startsWith("NOTIFY_") || name.startsWith("SERVER_")
                || name.equals("JAVA_TOOL_OPTIONS") || name.equals("JDK_JAVA_OPTIONS"));
        return builder;
    }

    private RunningApplication launch(ProcessBuilder builder) throws IOException {
        Process process = builder.start();
        var log = new ByteArrayOutputStream();
        var readyPort = new CompletableFuture<Integer>();
        // Drain continuously to avoid pipe backpressure. In-memory capture also
        // avoids Windows file-handle races when JUnit removes the temporary cwd.
        Thread reader = Thread.ofVirtual().start(() -> {
            try (var input = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = input.readLine()) != null) {
                    log.write((line + System.lineSeparator()).getBytes(StandardCharsets.UTF_8));
                    var matcher = SERVER_STARTED.matcher(line);
                    if (matcher.find()) readyPort.complete(Integer.parseInt(matcher.group(1)));
                }
                readyPort.completeExceptionally(new IllegalStateException("Application exited before HTTP readiness"));
            } catch (IOException exception) {
                readyPort.completeExceptionally(exception);
            }
        });
        return new RunningApplication(process, log, reader, readyPort);
    }

    private record RunningApplication(Process process, ByteArrayOutputStream log, Thread reader,
                                      CompletableFuture<Integer> readyPort)
            implements AutoCloseable {
        String output() {
            return log.toString(StandardCharsets.UTF_8);
        }

        @Override
        public void close() throws InterruptedException, IOException {
            process.destroy();
            if (!process.waitFor(10, TimeUnit.SECONDS)) process.destroyForcibly().waitFor();
            reader.join(5000);
            process.getOutputStream().close();
            process.getInputStream().close();
            process.getErrorStream().close();
        }
    }
}
