-- NTF-24: where confirmed-death transfers are sent.
-- Every save adds a row, so a transfer can use the destination that was current when it was
-- approved, and past destinations stay visible for audit.
CREATE TABLE transfer_destination (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    team       VARCHAR(40)  NOT NULL,
    method     VARCHAR(20)  NOT NULL,
    address    VARCHAR(254) NOT NULL,
    saved_by   VARCHAR(255) NOT NULL,
    saved_at   TIMESTAMPTZ  NOT NULL,
    CONSTRAINT ck_transfer_destination_team CHECK (team IN ('POLICY_ADMINISTRATION', 'CLAIMS')),
    CONSTRAINT ck_transfer_destination_method CHECK (method IN ('SECURE_EMAIL', 'SFTP'))
);

CREATE INDEX ix_transfer_destination_saved_at ON transfer_destination (saved_at DESC, id DESC);
