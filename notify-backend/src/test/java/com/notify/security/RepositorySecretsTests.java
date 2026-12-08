package com.notify.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/** NTF-5: scans every tracked and non-ignored new file, including CI, docs and tests. */
class RepositorySecretsTests {
    private static final String NAME = "[\\w.-]*(?:password|passwd|pwd|secret|token|api[_-]?key|access[_-]?key|private[_-]?key)";
    private static final Pattern QUOTED = Pattern.compile(
            "(?i)(?<![\\w.-])[\"']?" + NAME + "[\"']?\\s*[:=]\\s*[\"']([^\"'\\r\\n]+)[\"']");
    private static final Pattern UNQUOTED = Pattern.compile(
            "(?im)^\\s*(?:-\\s*)?" + NAME + "\\s*[:=]\\s*([^\\r\\n#]+)");
    private static final Pattern SECRET_DEFAULT = Pattern.compile(
            "(?i)\\$\\{" + NAME + ":([^}]*)}");
    private static final List<Pattern> MATERIAL = List.of(
            Pattern.compile("-----BEGIN (?:[A-Z0-9]+ )*PRIVATE KEY-----"),
            Pattern.compile("\\b(?:AKIA|ASIA)[A-Z0-9]{16}\\b"),
            Pattern.compile("\\bgh[pousr]_[A-Za-z0-9]{36,}\\b|\\bgithub_pat_[A-Za-z0-9_]{22,}\\b"),
            Pattern.compile("\\bxox[baprs]-[A-Za-z0-9-]{10,}\\b"),
            Pattern.compile("\\beyJ[A-Za-z0-9_-]+\\.eyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\b"),
            Pattern.compile("(?i)\\b(?:jdbc:)?[a-z][a-z0-9+.-]*://[^\\s/:@\"']+:[^\\s/@\"']+@"));
    private static final Pattern PRIVATE_FILE = Pattern.compile(
            "(?i)(?:^|/)(?:\\.env(?:\\..*)?|[^/]+\\.(?:pem|key|p12|pfx|jks|keystore)|id_(?:rsa|dsa|ecdsa|ed25519))$");

    @Test
    void repositoryContainsNoCredentialLiteralsOrPrivateFiles() throws Exception {
        Path root = root();
        var findings = new ArrayList<String>();
        // --cached deliberately includes force-added ignored files. Deleted files are skipped.
        String files = git(root, "ls-files", "--cached", "--others", "--exclude-standard", "-z");
        for (String name : files.split("\u0000")) {
            Path file = root.resolve(name);
            if (!Files.isRegularFile(file)) continue;
            if (PRIVATE_FILE.matcher(name).find() && !file.getFileName().toString().equals(".env.example")) {
                findings.add(name + ": private configuration or key file");
            }
            byte[] bytes = Files.readAllBytes(file);
            // Binary assets are still checked for recognizable key/token material.
            String content = new String(bytes, StandardCharsets.UTF_8);
            String[] lines = content.split("\\R");
            boolean configuration = name.matches(".*\\.(?:ya?ml|properties|toml|ini|conf)$")
                    || file.getFileName().toString().startsWith(".env");
            for (int i = 0; i < lines.length; i++) {
                if (containsSecret(lines[i], configuration)) findings.add(name + ":" + (i + 1));
            }
        }
        // Paths/line numbers only: never include matched values in build logs.
        assertThat(findings).as("Possible committed secrets (file:line only)").isEmpty();
    }

    @Test
    void exampleConfigurationListsUniqueVariableNamesWithNoValues() throws Exception {
        var names = new ArrayList<String>();
        for (String line : Files.readAllLines(root().resolve(".env.example"))) {
            if (line.isBlank() || line.stripLeading().startsWith("#")) continue;
            assertThat(line.matches("[A-Z][A-Z0-9_]*=")).as("example entries must have empty values").isTrue();
            names.add(line.substring(0, line.indexOf('=')));
        }
        assertThat(names).doesNotHaveDuplicates().contains("POSTGRES_USER", "POSTGRES_PASSWORD");
    }

    @Test
    void gitAndDockerExcludeLocalSecrets() throws Exception {
        Path root = root();
        for (String name : List.of(".env", ".env.local", "frontend/.env.production", ".certs/probe.pem",
                "probe.key", "probe.p12", "probe.pfx", "probe.jks", "probe.keystore", "id_rsa", "id_ed25519")) {
            assertThat(git(root, "check-ignore", "--no-index", name).strip()).isEqualTo(name);
        }
        List<String> dockerIgnore = Files.readAllLines(root.resolve(".dockerignore"));
        assertThat(dockerIgnore).contains("**/.env", "**/.env.*", "**/*.pem", "**/*.key", "**/.certs",
                "**/*.p12", "**/*.pfx", "**/*.jks", "**/*.keystore", "**/id_rsa", "**/id_ed25519");
    }

    @ParameterizedTest
    @ValueSource(strings = {"POSTGRES_PASSWORD", "password", "api_key", "client_secret", "accessToken", "PRIVATE_KEY"})
    void detectsLiteralCredentialsInConfigurationAndCode(String name) {
        String generated = UUID.randomUUID().toString();
        assertThat(containsSecret(String.join("", name, "=", generated), true)).isTrue();
        assertThat(containsSecret(String.join("", "\"", name, "\": \"", generated, "\""), false)).isTrue();
        assertThat(containsSecret(String.join("", "String ", name, " = \"", generated, "\";"), false)).isTrue();
        assertThat(containsSecret(String.join("", "${", name, ":", generated, "}"), false)).isTrue();
        assertThat(containsSecret(String.join("", "${", name, ":-", generated, "}"), false)).isTrue();
    }

    @Test
    void detectsKeyMaterialTokensAndCredentialsInUrlsWithoutAssignments() {
        for (String material : List.of(
                String.join("", "-----BEGIN ", "RSA PRIVATE KEY-----"),
                "AKIA" + "A".repeat(16), "ghp_" + "a".repeat(36),
                "eyJ" + "a".repeat(10) + ".eyJ" + "b".repeat(10) + "." + "c".repeat(10),
                String.join("", "jdbc:postgresql://", "user:", UUID.randomUUID().toString(), "@localhost/db"))) {
            assertThat(containsSecret(material, false)).as("recognizes generated credential material").isTrue();
        }
    }

    @Test
    void permitsEmptyValuesEnvironmentReferencesAndRequiredVariableMessages() {
        for (String name : List.of("POSTGRES_PASSWORD", "API_KEY")) {
            for (String reference : List.of("", "${" + name + "}", "${" + name + ":}",
                    "${" + name + ":-}", "${" + name + ":?Set " + name + " in .env}", "${{ secrets.GITHUB_TOKEN }}")) {
                assertThat(containsSecret(String.join("", name, "=", reference), true)).isFalse();
                assertThat(containsSecret(String.join("", name, ": \"", reference, "\""), true)).isFalse();
            }
        }
    }

    private static boolean containsSecret(String line, boolean configuration) {
        if (MATERIAL.stream().anyMatch(pattern -> pattern.matcher(line).find())) return true;
        var defaults = SECRET_DEFAULT.matcher(line);
        while (defaults.find()) {
            String value = defaults.group(1);
            // Compose's required/conditional forms do not contain fallback credentials.
            if (value.startsWith("?") || value.startsWith("+")) continue;
            if (value.startsWith("-")) value = value.substring(1);
            if (!value.isEmpty()) return true;
        }
        if (line.stripLeading().startsWith("#") || line.stripLeading().startsWith("//")) return false;
        var quoted = QUOTED.matcher(line);
        while (quoted.find()) {
            if (!quoted.group(1).isBlank() && isLiteralValue(quoted.group(1))) return true;
        }
        if (configuration) {
            var unquoted = UNQUOTED.matcher(line);
            if (unquoted.find()) {
                String value = unquoted.group(1).strip();
                if ((value.startsWith("\"") && value.endsWith("\""))
                        || (value.startsWith("'") && value.endsWith("'"))) {
                    value = value.substring(1, value.length() - 1);
                }
                return !value.isEmpty() && isLiteralValue(value);
            }
        }
        return false;
    }

    private static boolean isLiteralValue(String value) {
        return !value.equals("%s") && !(value.startsWith("${") && value.endsWith("}"));
    }

    private static Path root() throws Exception {
        return Path.of(git(Path.of("."), "rev-parse", "--show-toplevel").strip());
    }

    private static String git(Path directory, String... arguments) throws IOException, InterruptedException {
        var command = new ArrayList<>(List.of("git", "-C", directory.toAbsolutePath().toString()));
        command.addAll(Arrays.asList(arguments));
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.waitFor()).as("git command succeeds").isZero();
        return output;
    }
}
