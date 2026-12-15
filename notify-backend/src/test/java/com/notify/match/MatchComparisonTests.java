package com.notify.match;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import com.notify.notice.ObituaryNotice;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MatchComparisonTests {
    private final MatchComparisonService comparison = new MatchComparisonService();

    @Test
    void fullNameUsesNoticeSearchNormalization() {
        assertThat(comparison.name(client("Marc Andre", "1961-01-01", "Laval", null, null),
                notice("Marc-André", 1961, null, "Laval", null)).result())
                .isEqualTo(MatchComparisonService.Result.AGREES);
        assertThat(comparison.name(client("Marc Roy", "1961-01-01", "Laval", null, null),
                notice("Marc-André", 1961, null, "Laval", null)).result())
                .isEqualTo(MatchComparisonService.Result.DIFFERS);
    }

    @Test
    void birthDateComparesYearAndShowsFullDateWithAgeWhenAvailable() {
        var client = client("Jean", "1948-03-12", "Laval", null, null);
        var full = comparison.birthDate(client, notice("Jean", 1948, "1948-03-12", "Laval", null));
        assertThat(full.noticeValue()).isEqualTo("1948-03-12 (age 78)");
        assertThat(full.result()).isEqualTo(MatchComparisonService.Result.AGREES);
        assertThat(comparison.birthDate(client, notice("Jean", 1948, null, "Laval", null)).noticeValue())
                .isEqualTo("1948");
        assertThat(comparison.birthDate(client, notice("Jean", 1949, null, "Laval", null)).result())
                .isEqualTo(MatchComparisonService.Result.DIFFERS);
        assertThat(comparison.birthDate(client, notice("Jean", 1948, "1948-04-12", "Laval", null)).result())
                .isEqualTo(MatchComparisonService.Result.DIFFERS);
        assertThat(comparison.birthDate(client, notice("Jean", null, null, "Laval", null)).result())
                .isEqualTo(MatchComparisonService.Result.NO_INFORMATION);
    }

    @Test
    void cityUsesNormalizedComparisonAndMissingNoticeIsUnknown() {
        var client = client("Jean", "1948-03-12", "Québec", null, null);
        assertThat(comparison.city(client, notice("Jean", 1948, null, "Quebec", null)).result())
                .isEqualTo(MatchComparisonService.Result.AGREES);
        assertThat(comparison.city(client, notice("Jean", 1948, null, "Laval", null)).result())
                .isEqualTo(MatchComparisonService.Result.DIFFERS);
        assertThat(comparison.city(client, notice("Jean", 1948, null, null, null)).result())
                .isEqualTo(MatchComparisonService.Result.NO_INFORMATION);
    }

    @Test
    void spouseDistinguishesExactDifferentSurnameDifferentPersonAndMissing() {
        var client = client("Jean", "1948-03-12", "Laval", "Louise Tremblay", null);
        assertThat(comparison.spouse(client, notice("Jean", 1948, null, "Laval", "louise tremblay")).result())
                .isEqualTo(MatchComparisonService.Result.AGREES);
        var review = comparison.spouse(client, notice("Jean", 1948, null, "Laval", "Louise Gagnon"));
        assertThat(review.result()).isEqualTo(MatchComparisonService.Result.NEEDS_REVIEW);
        assertThat(review.hint()).isEqualTo(MatchComparisonService.SPOUSE_HINT);
        assertThat(comparison.spouse(client, notice("Jean", 1948, null, "Laval", "Marie Roy")).result())
                .isEqualTo(MatchComparisonService.Result.DIFFERS);
        assertThat(comparison.spouse(client, notice("Jean", 1948, null, "Laval", null)).result())
                .isEqualTo(MatchComparisonService.Result.NO_INFORMATION);
        assertThat(comparison.spouse(client, notice("Jean", 1948, null, "Laval", "Louise")).result())
                .isEqualTo(MatchComparisonService.Result.NO_INFORMATION);
    }

    @Test
    void missingClientDeathDateIsInformationNotDisagreement() {
        var notice = notice("Jean", 1948, null, "Laval", null);
        var unknown = comparison.deathDate(client("Jean", "1948-03-12", "Laval", null, null), notice);
        assertThat(unknown.clientValue()).isEqualTo("Not on record");
        assertThat(unknown.result()).isEqualTo(MatchComparisonService.Result.NO_INFORMATION);
        assertThat(comparison.deathDate(client("Jean", "1948-03-12", "Laval", null, "2026-10-21"),
                notice).result()).isEqualTo(MatchComparisonService.Result.AGREES);
        assertThat(comparison.deathDate(client("Jean", "1948-03-12", "Laval", null, "2026-10-20"),
                notice).result()).isEqualTo(MatchComparisonService.Result.DIFFERS);
    }

    @Test
    void strengthBoundariesAreComputedInOnePlace() {
        assertThat(MatchStrength.fromScore(59)).isEqualTo(MatchStrength.WEAK);
        assertThat(MatchStrength.fromScore(60)).isEqualTo(MatchStrength.POSSIBLE);
        assertThat(MatchStrength.fromScore(89)).isEqualTo(MatchStrength.POSSIBLE);
        assertThat(MatchStrength.fromScore(90)).isEqualTo(MatchStrength.STRONG);
        assertThatThrownBy(() -> MatchStrength.fromScore(101)).isInstanceOf(IllegalArgumentException.class);
    }

    private static ClientRecord client(String name, String born, String city, String spouse, String died) {
        return new ClientRecord(UUID.randomUUID(), "L-1", name, LocalDate.parse(born), city, spouse,
                ClientRecord.PolicyStatus.ACTIVE, died == null ? null : LocalDate.parse(died));
    }

    private static ObituaryNotice notice(String name, Integer year, String born, String city, String spouse) {
        return new ObituaryNotice(name, year, born == null ? null : LocalDate.parse(born),
                LocalDate.parse("2026-10-21"), city, spouse, "La Presse", LocalDate.parse("2026-10-23"),
                "Fictional notice", "https://example.com/notice", Instant.EPOCH);
    }
}
