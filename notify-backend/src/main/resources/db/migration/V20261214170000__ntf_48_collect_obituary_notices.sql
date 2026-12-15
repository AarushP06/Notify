-- NTF-48: obituary notices are collected automatically, once a day, at a time an employee sets.

-- Where notices are collected from. NTF-14 (Manage obituary sources) adds the screens to edit them.
CREATE TABLE obituary_source (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name       VARCHAR(120) NOT NULL,
    feed_url   VARCHAR(500) NOT NULL,
    active     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_obituary_source_name UNIQUE (name),
    CONSTRAINT ck_obituary_source_feed_url CHECK (feed_url LIKE 'https://%')
);

-- The one collection schedule: a daily time of day, in notify.timezone (America/Toronto).
CREATE TABLE collection_schedule (
    id       SMALLINT     PRIMARY KEY DEFAULT 1,
    run_time TIME         NOT NULL,
    saved_by VARCHAR(255) NOT NULL,
    saved_at TIMESTAMPTZ  NOT NULL,
    CONSTRAINT ck_collection_schedule_single_row CHECK (id = 1)
);

-- One row per collection run: when it started and ended, and how many notices it collected.
CREATE TABLE collection_run (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    started_at        TIMESTAMPTZ NOT NULL,
    ended_at          TIMESTAMPTZ,
    notices_collected INTEGER     NOT NULL DEFAULT 0,
    sources_failed    INTEGER     NOT NULL DEFAULT 0,
    status            VARCHAR(30) NOT NULL,
    CONSTRAINT ck_collection_run_status
        CHECK (status IN ('RUNNING', 'COMPLETED', 'COMPLETED_WITH_ERRORS', 'FAILED')),
    CONSTRAINT ck_collection_run_counts CHECK (notices_collected >= 0 AND sources_failed >= 0),
    CONSTRAINT ck_collection_run_ended CHECK (ended_at IS NULL OR ended_at >= started_at)
);

CREATE INDEX ix_collection_run_started_at ON collection_run (started_at DESC, id DESC);

-- What each source gave in a run, so a failing source can be found (NTF-26 reports unavailable sources).
CREATE TABLE collection_run_source (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    run_id            BIGINT       NOT NULL REFERENCES collection_run (id) ON DELETE CASCADE,
    source_id         BIGINT       NOT NULL REFERENCES obituary_source (id),
    started_at        TIMESTAMPTZ  NOT NULL,
    ended_at          TIMESTAMPTZ  NOT NULL,
    notices_collected INTEGER      NOT NULL,
    error             VARCHAR(500),
    CONSTRAINT ck_collection_run_source_count CHECK (notices_collected >= 0)
);

CREATE INDEX ix_collection_run_source_run ON collection_run_source (run_id);

-- Collected notices remember their source and the run that collected them, and the same notice
-- (same address) is only stored once.
ALTER TABLE obituary_notice ADD COLUMN source_id BIGINT REFERENCES obituary_source (id);
ALTER TABLE obituary_notice ADD COLUMN collection_run_id BIGINT REFERENCES collection_run (id) ON DELETE SET NULL;
CREATE INDEX ix_obituary_notice_collection_run ON obituary_notice (collection_run_id);
CREATE UNIQUE INDEX uq_obituary_notice_source_url ON obituary_notice (source_url) WHERE source_url IS NOT NULL;
