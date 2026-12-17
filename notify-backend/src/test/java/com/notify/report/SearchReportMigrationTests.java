package com.notify.report;

import java.sql.DriverManager;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
class SearchReportMigrationTests {
    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    @Test
    void currentMainDatabaseUpgradesInOrderWithoutChangingExistingData() throws Exception {
        var main = Flyway.configure().dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration").target("20261216120000").load();
        main.migrate();
        main.validate();
        assertThat(main.info().current().getVersion().toString()).isEqualTo("20261216120000");
        try (var connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
             var statement = connection.createStatement()) {
            statement.executeUpdate("""
                    insert into obituary_notice (full_name, death_date, newspaper, published_on, notice_text, source_url, collected_at)
                    values ('Fictional preserved notice', '2026-12-10', 'Sample publisher', '2026-12-10',
                    'Preserved notice text', 'https://example.com/ntf37-upgrade', '2026-12-10T12:00:00Z')
                    """);
            var updated = Flyway.configure().dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                    .locations("classpath:db/migration").target("20261216140000").validateMigrationNaming(true).load();
            assertThat(updated.getConfiguration().isOutOfOrder()).isFalse();
            assertThat(updated.getConfiguration().isValidateOnMigrate()).isTrue();
            var result = updated.migrate();
            assertThat(result.migrationsExecuted).isEqualTo(1);
            assertThat(updated.info().current().getScript())
                    .isEqualTo("V20261216140000__ntf_37_record_staff_notice_searches.sql");
            updated.validate();
            assertThat(updated.info().pending()).isEmpty();
            assertThat(updated.migrate().migrationsExecuted).isZero();
            try (var rows = statement.executeQuery("select notice_text from obituary_notice where source_url = 'https://example.com/ntf37-upgrade'")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString(1)).isEqualTo("Preserved notice text");
            }
            try (var rows = statement.executeQuery("select count(*) from notice_search_execution")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getInt(1)).isZero();
            }
        }
    }
}
