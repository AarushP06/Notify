-- NTF-42: client ticket submission. PostgreSQL owns the immutable display number.
CREATE TABLE support_ticket (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    ticket_number VARCHAR(24) GENERATED ALWAYS AS
        ('SUP-' || lpad(id::text, greatest(6, length(id::text)), '0')) STORED NOT NULL,
    client_account_id BIGINT NOT NULL REFERENCES client_account(id),
    subject VARCHAR(200) NOT NULL,
    description VARCHAR(5000) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uk_support_ticket_number UNIQUE (ticket_number),
    CONSTRAINT ck_support_ticket_subject CHECK (subject ~ '[^[:space:]]'),
    CONSTRAINT ck_support_ticket_description CHECK (description ~ '[^[:space:]]')
);
