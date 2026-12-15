package com.notify.investigation;

import java.time.Instant;
import java.util.UUID;

import com.notify.match.CandidateMatch;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** NTF-40: the closing rules of the ReviewRecord aggregate, without a database. */
class ReviewRecordTests {

    private static final Instant OPENED = Instant.parse("2026-12-14T15:00:00Z");
    private static final Instant CLOSED = Instant.parse("2026-12-15T15:00:00Z");
    private static final CandidateMatch.Status PENDING = CandidateMatch.Status.PENDING;

    private final ReviewRecord record = new ReviewRecord(UUID.randomUUID(), OPENED);

    @Test
    void aCaseWithoutAReviewIsOpen() {
        assertThat(record.getStatus()).isEqualTo(ReviewStatus.IN_REVIEW);
        assertThat(record.isOpen()).isTrue();
        assertThat(record.getOutcome()).isNull();
    }

    @Test
    void closesAsDeathConfirmedWithEvidence() {
        record.closeAsDeathConfirmed(CandidateMatch.Status.CONFIRMED, 1, "Obituary and funeral home confirm it.",
                "auth0|avery", CLOSED);

        assertThat(record.getStatus()).isEqualTo(ReviewStatus.CLOSED);
        assertThat(record.getOutcome()).isEqualTo(Outcome.DEATH_CONFIRMED);
        assertThat(record.getClosingNote()).isEqualTo("Obituary and funeral home confirm it.");
        assertThat(record.getClosedBy()).isEqualTo("auth0|avery");
        assertThat(record.getClosedAt()).isEqualTo(CLOSED);
        assertThat(record.getUpdatedAt()).isEqualTo(CLOSED);
    }

    @Test
    void refusesWithoutEvidenceAndStaysOpen() {
        assertThatThrownBy(() -> record.closeAsDeathConfirmed(PENDING, 0, "The obituary matches.", "auth0|avery", CLOSED))
                .isInstanceOf(ReviewRecord.EvidenceRequiredException.class);

        assertThat(record.isOpen()).isTrue();
        assertThat(record.getOutcome()).isNull();
        assertThat(record.getClosedAt()).isNull();
    }

    @Test
    void refusesWhenTheMatchWasDismissed() {
        assertThatThrownBy(() -> record.closeAsDeathConfirmed(CandidateMatch.Status.DISMISSED, 1, "Confirmed.",
                "auth0|avery", CLOSED)).isInstanceOf(ReviewRecord.MatchDismissedException.class);
        assertThat(record.isOpen()).isTrue();
    }

    @Test
    void cannotBeClosedTwice() {
        record.closeAsDeathConfirmed(PENDING, 1, "Confirmed.", "auth0|avery", CLOSED);

        assertThatThrownBy(() -> record.closeAsDeathConfirmed(PENDING, 1, "Again.", "auth0|other", CLOSED.plusSeconds(60)))
                .isInstanceOf(ReviewRecord.AlreadyClosedException.class);
        assertThat(record.getClosedBy()).isEqualTo("auth0|avery");
    }
}
