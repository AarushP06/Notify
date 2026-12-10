-- NTF-3 (US-01.6, UC-05): staff accounts managed by managers, and the activity history.
-- Passwords and sign-in stay in Auth0; Notify keeps the profile, role and permissions and
-- links each account to its Auth0 user through the token subject ("sub" claim).
CREATE TABLE user_account (
    id           UUID                     PRIMARY KEY,
    auth_subject VARCHAR(255)             NOT NULL,
    full_name    VARCHAR(150)             NOT NULL,
    email        VARCHAR(254)             NOT NULL,
    role         VARCHAR(20)              NOT NULL,
    language     VARCHAR(2)               NOT NULL,
    active       BOOLEAN                  NOT NULL,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_user_account_auth_subject UNIQUE (auth_subject),
    CONSTRAINT ck_user_account_role CHECK (role IN ('EMPLOYEE', 'MANAGER')),
    CONSTRAINT ck_user_account_language CHECK (language IN ('EN', 'FR'))
);

-- Emails are compared without case, so Ana@x.test and ana@x.test are the same account.
CREATE UNIQUE INDEX uk_user_account_email ON user_account (LOWER(email));

CREATE TABLE user_account_permission (
    user_account_id UUID        NOT NULL REFERENCES user_account (id) ON DELETE CASCADE,
    permission      VARCHAR(30) NOT NULL,
    PRIMARY KEY (user_account_id, permission),
    CONSTRAINT ck_user_account_permission CHECK (permission IN ('CLOSE_CASES', 'GENERATE_REPORTS', 'APPROVE_TRANSFERS'))
);

-- Append-only history of account changes ("who changed what"). Entries are never updated.
-- user_account_id is kept as a plain value (no foreign key) so the history outlives a deleted account.
CREATE TABLE activity_log (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_account_id UUID                     NOT NULL,
    action          VARCHAR(50)              NOT NULL,
    details         VARCHAR(500),
    performed_by    VARCHAR(255)             NOT NULL,
    occurred_at     TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX ix_activity_log_user_account ON activity_log (user_account_id, occurred_at DESC);
