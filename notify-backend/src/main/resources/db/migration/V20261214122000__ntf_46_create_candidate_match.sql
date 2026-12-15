-- NTF-46: minimum policy-client record shared with NTF-45. This is distinct from
-- client_account (web sign-in); NTF-45 can add search indexes/fields later.
CREATE TABLE client_record (
    id UUID PRIMARY KEY,
    policy_number VARCHAR(30) NOT NULL UNIQUE,
    full_name VARCHAR(200) NOT NULL,
    birth_date DATE NOT NULL,
    city VARCHAR(120) NOT NULL,
    spouse_name VARCHAR(200),
    policy_status VARCHAR(10) NOT NULL,
    date_of_death DATE,
    CONSTRAINT ck_client_record_policy_status CHECK (policy_status IN ('ACTIVE', 'LAPSED'))
);

-- NTF-48 can populate these structured values during collection. They are set
-- only by fictional dev samples for now; never infer a spouse from notice_text.
ALTER TABLE obituary_notice ADD COLUMN birth_date DATE;
ALTER TABLE obituary_notice ADD COLUMN spouse_name VARCHAR(200);

CREATE TABLE candidate_match (
    id UUID PRIMARY KEY,
    case_number BIGINT NOT NULL,
    obituary_notice_id BIGINT NOT NULL REFERENCES obituary_notice(id),
    client_record_id UUID NOT NULL REFERENCES client_record(id),
    score INTEGER NOT NULL,
    status VARCHAR(10) NOT NULL,
    assigned_to UUID REFERENCES user_account(id),
    created_at TIMESTAMPTZ NOT NULL,
    decided_at TIMESTAMPTZ,
    -- Auth subject, not an account FK: dev users and removed accounts remain attributable.
    decided_by VARCHAR(255),
    decision_reason VARCHAR(500),
    CONSTRAINT ck_candidate_match_score CHECK (score BETWEEN 0 AND 100),
    CONSTRAINT ck_candidate_match_status CHECK (status IN ('PENDING', 'CONFIRMED', 'DISMISSED')),
    CONSTRAINT uk_candidate_match_pair UNIQUE (obituary_notice_id, client_record_id)
);
CREATE INDEX ix_candidate_match_case_number ON candidate_match(case_number);

-- Append-only history belongs to the match, whereas activity_log belongs to an account.
-- In particular, repeated NOT_SURE decisions can be retained while status stays PENDING.
CREATE TABLE match_decision (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    candidate_match_id UUID NOT NULL REFERENCES candidate_match(id),
    decision VARCHAR(20) NOT NULL,
    reason VARCHAR(500),
    decided_at TIMESTAMPTZ NOT NULL,
    decided_by VARCHAR(255) NOT NULL,
    CONSTRAINT ck_match_decision CHECK (decision IN ('SAME_PERSON', 'DIFFERENT_PERSON', 'NOT_SURE'))
);
CREATE INDEX ix_match_decision_match_time ON match_decision(candidate_match_id, decided_at DESC, id DESC);
