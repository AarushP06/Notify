-- NTF-40 (US-03.3, UC-10 Scenario 1): close an investigation as death confirmed.
--
-- An investigation is an NTF-46 case: one candidate_match (case number, client record and obituary
-- notice). review_record holds how the case was resolved (the ReviewRecord aggregate of UC-10,
-- Figure 61), one row per case. A case without a row is still in review. Match decisions
-- (match_decision) stay NTF-46's: confirming "same person" does not close a case.
CREATE TABLE review_record (
    candidate_match_id UUID                     PRIMARY KEY REFERENCES candidate_match (id),
    status             VARCHAR(20)              NOT NULL,
    outcome            VARCHAR(20),
    closing_note       VARCHAR(1000),
    closed_by          VARCHAR(255),
    closed_at          TIMESTAMP WITH TIME ZONE,
    created_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    version            BIGINT                   NOT NULL DEFAULT 0,
    CONSTRAINT ck_review_record_status CHECK (status IN ('IN_REVIEW', 'CLOSED')),
    CONSTRAINT ck_review_record_outcome CHECK (outcome IN ('DEATH_CONFIRMED', 'CLIENT_ALIVE')),
    -- A closed record always has its outcome, note and who closed it; an open one has none of them.
    CONSTRAINT ck_review_record_closed CHECK (
        (status = 'CLOSED' AND outcome IS NOT NULL AND closing_note IS NOT NULL
            AND closed_by IS NOT NULL AND closed_at IS NOT NULL)
        OR (status = 'IN_REVIEW' AND outcome IS NULL AND closed_at IS NULL))
);

-- Evidence and notes attached to a case (EvidenceCheck in UC-10). NTF-47 adds the API to create
-- them; NTF-40 only needs to know whether a case has any.
CREATE TABLE evidence_check (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    candidate_match_id UUID                     NOT NULL REFERENCES candidate_match (id),
    kind               VARCHAR(20)              NOT NULL,
    content            VARCHAR(2000)            NOT NULL,
    added_by           VARCHAR(255)             NOT NULL,
    added_at           TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ck_evidence_check_kind CHECK (kind IN ('NOTE', 'LINK', 'DOCUMENT'))
);

CREATE INDEX ix_evidence_check_case ON evidence_check (candidate_match_id, added_at);

-- "The client is marked as confirmed deceased" uses NTF-46's client_record.date_of_death,
-- set to the notice's date of death when the case is closed. No new column is needed.
