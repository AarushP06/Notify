package com.notify.notice;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import com.notify.notice.SyntheticClientCatalog.Profile;
import org.junit.jupiter.api.Test;
import static com.notify.notice.ClientMatchingRules.Attribute.*;
import static com.notify.notice.ClientMatchingRules.Status.*;
import static org.assertj.core.api.Assertions.*;

class ClientMatchingRulesTests {
    static ObituaryNotice notice(String name, Integer year, String city) {
        return new ObituaryNotice(name, year, LocalDate.of(2026, 10, 21), city, "Fictional source",
                LocalDate.of(2026, 10, 23), "Synthetic obituary fixture.",
                NoticeResponses.DEVELOPMENT_NOTICE_PREFIX + UUID.randomUUID(), Instant.parse("2026-10-23T12:00:00Z"));
    }

    @Test void corroboratedNameMatchesWithEvidence() {
        var result = ClientMatchingRules.compare(new Profile("SYN-TEST", "Jean Tremblay", 1948, "Laval"),
                notice("Jean Tremblay", 1948, "Laval")).orElseThrow();
        assertThat(result.status()).isEqualTo(POTENTIAL_MATCH);
        assertThat(result.matchingAttributes()).containsExactly(NAME, BIRTH_YEAR, CITY);
        assertThat(result.conflictingAttributes()).isEmpty();
    }

    @Test void normalizationReusesNtf44RulesIncludingAccentsAndPunctuation() {
        var result = ClientMatchingRules.compare(new Profile("SYN-TEST", "  CÉLINE   O’NEILL-SAMPLE ", 1949, " Montréal "),
                notice("Celine O'Neill Sample", 1949, "MONTREAL")).orElseThrow();
        assertThat(result.status()).isEqualTo(POTENTIAL_MATCH);
        assertThat(result.matchingAttributes()).containsExactly(NAME, BIRTH_YEAR, CITY);
    }

    @Test void differentNameAndPartialNameAreNotMatches() {
        var client = new Profile("SYN-TEST", "Jean Tremblay", 1948, "Laval");
        assertThat(ClientMatchingRules.compare(client, notice("Jane Tremblay", 1948, "Laval"))).isEmpty();
        assertThat(ClientMatchingRules.compare(client, notice("Jean Paul Tremblay", 1948, "Laval"))).isEmpty();
    }

    @Test void conflictingBirthYearVetoesCorroboratingCity() {
        var result = ClientMatchingRules.compare(new Profile("SYN-TEST", "Jean Tremblay", 1975, "Laval"),
                notice("Jean Tremblay", 1948, "Laval")).orElseThrow();
        assertThat(result.status()).isEqualTo(CONFLICTING_INFORMATION);
        assertThat(result.conflictingAttributes()).containsExactly(BIRTH_YEAR);
    }

    @Test void conflictingCityIsExplicitEvenWhenBirthYearMatches() {
        var result = ClientMatchingRules.compare(new Profile("SYN-TEST", "Jean Tremblay", 1948, "Québec"),
                notice("Jean Tremblay", 1948, "Laval")).orElseThrow();
        assertThat(result.status()).isEqualTo(CONFLICTING_INFORMATION);
        assertThat(result.conflictingAttributes()).containsExactly(CITY);
    }

    @Test void missingOrBlankOptionalInformationIsAmbiguousAndNeverInvented() {
        var client = new Profile("SYN-TEST", "Lucien Gagnon", 1940, "Montréal");
        for (String city : new String[]{null, "", "  "}) {
            var result = ClientMatchingRules.compare(client, notice("Lucien Gagnon", null, city)).orElseThrow();
            assertThat(result.status()).isEqualTo(AMBIGUOUS);
            assertThat(result.matchingAttributes()).containsExactly(NAME);
            assertThat(result.conflictingAttributes()).isEmpty();
        }
    }

    @Test void eitherAvailableCorroboratingAttributeCanSupportAPotentialMatch() {
        var client = new Profile("SYN-TEST", "Jean Tremblay", 1948, "Laval");
        assertThat(ClientMatchingRules.compare(client, notice("Jean Tremblay", null, "Laval")).orElseThrow().status())
                .isEqualTo(POTENTIAL_MATCH);
        assertThat(ClientMatchingRules.compare(client, notice("Jean Tremblay", 1948, null)).orElseThrow().status())
                .isEqualTo(POTENTIAL_MATCH);
        assertThat(ClientMatchingRules.compare(new Profile("SYN-TEST", "Jean Tremblay", null, null),
                notice("Jean Tremblay", 1948, "Laval")).orElseThrow().status()).isEqualTo(AMBIGUOUS);
    }
}
