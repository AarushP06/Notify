-- NTF-43: managers answer and close client support tickets; clients see the replies in their portal.

-- OPEN: waiting for an answer. ANSWERED: a manager replied. CLOSED: no longer in the open list.
ALTER TABLE support_ticket ADD COLUMN status VARCHAR(10) NOT NULL DEFAULT 'OPEN';
ALTER TABLE support_ticket ADD CONSTRAINT ck_support_ticket_status CHECK (status IN ('OPEN', 'ANSWERED', 'CLOSED'));
ALTER TABLE support_ticket ADD COLUMN last_activity_at TIMESTAMPTZ;
UPDATE support_ticket SET last_activity_at = created_at;
ALTER TABLE support_ticket ALTER COLUMN last_activity_at SET NOT NULL;
ALTER TABLE support_ticket ADD COLUMN closed_at TIMESTAMPTZ;
ALTER TABLE support_ticket ADD COLUMN closed_by VARCHAR(255);
ALTER TABLE support_ticket ADD CONSTRAINT ck_support_ticket_closed CHECK ((status = 'CLOSED') = (closed_at IS NOT NULL));
-- The client's notification: true while a reply or the closing has not been seen by the client.
ALTER TABLE support_ticket ADD COLUMN client_unread BOOLEAN NOT NULL DEFAULT FALSE;

CREATE INDEX ix_support_ticket_status_activity ON support_ticket (status, last_activity_at DESC, id DESC);
CREATE INDEX ix_support_ticket_client_activity ON support_ticket (client_account_id, last_activity_at DESC, id DESC);

-- A manager's reply. author_subject is the signed-in identity; author_name is kept for display,
-- so a reply stays attributable if the account is later removed.
CREATE TABLE support_ticket_reply (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    ticket_id      BIGINT        NOT NULL REFERENCES support_ticket (id) ON DELETE CASCADE,
    message        VARCHAR(5000) NOT NULL,
    author_subject VARCHAR(255)  NOT NULL,
    author_name    VARCHAR(200)  NOT NULL,
    created_at     TIMESTAMPTZ   NOT NULL,
    CONSTRAINT ck_support_ticket_reply_message CHECK (message ~ '[^[:space:]]')
);

CREATE INDEX ix_support_ticket_reply_ticket ON support_ticket_reply (ticket_id, created_at, id);
