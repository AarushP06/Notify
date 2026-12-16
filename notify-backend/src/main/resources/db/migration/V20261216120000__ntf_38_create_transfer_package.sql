-- NTF-38 (US-04.1): a transfer package, prepared by an employee once a case is closed as death
-- confirmed (NTF-40), and waiting for a manager's review (NTF-33 approves or rejects it).
--
-- The package keeps a copy of the client details, the obituary notice and the evidence as they were
-- when it was prepared, so the manager reviews exactly what the employee sent even if a record
-- changes later. One package per case.
CREATE TABLE transfer_package (
    id                    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    candidate_match_id    UUID          NOT NULL REFERENCES candidate_match (id),
    case_number           BIGINT        NOT NULL,
    status                VARCHAR(20)   NOT NULL,

    client_policy_number  VARCHAR(30)   NOT NULL,
    client_full_name      VARCHAR(200)  NOT NULL,
    client_birth_date     DATE          NOT NULL,
    client_city           VARCHAR(120)  NOT NULL,
    client_date_of_death  DATE          NOT NULL,

    notice_id             BIGINT        NOT NULL REFERENCES obituary_notice (id),
    notice_full_name      VARCHAR(200)  NOT NULL,
    notice_death_date     DATE          NOT NULL,
    notice_newspaper      VARCHAR(120)  NOT NULL,
    notice_published_on   DATE          NOT NULL,
    notice_source_url     VARCHAR(500),

    closing_note          VARCHAR(1000) NOT NULL,
    closed_by             VARCHAR(255)  NOT NULL,
    closed_at             TIMESTAMPTZ   NOT NULL,

    requested_by          VARCHAR(255)  NOT NULL,
    requested_at          TIMESTAMPTZ   NOT NULL,

    CONSTRAINT uk_transfer_package_case UNIQUE (candidate_match_id),
    -- NTF-33 adds the approved and rejected statuses.
    CONSTRAINT ck_transfer_package_status CHECK (status IN ('PENDING_APPROVAL'))
);

CREATE INDEX ix_transfer_package_requested_at ON transfer_package (requested_at DESC, id DESC);

-- The case's evidence (NTF-47's evidence_check), copied in the order it was added.
CREATE TABLE transfer_package_evidence (
    transfer_package_id BIGINT        NOT NULL REFERENCES transfer_package (id),
    position            INTEGER       NOT NULL,
    kind                VARCHAR(20)   NOT NULL,
    content             VARCHAR(2000) NOT NULL,
    added_by            VARCHAR(255)  NOT NULL,
    added_at            TIMESTAMPTZ   NOT NULL,
    PRIMARY KEY (transfer_package_id, position),
    CONSTRAINT ck_transfer_package_evidence_kind CHECK (kind IN ('NOTE', 'LINK', 'DOCUMENT'))
);
