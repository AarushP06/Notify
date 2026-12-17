-- NTF-33 (US-04.2): a manager approves or rejects a transfer package (NTF-38), and the employee who
-- prepared it is told in Notify.

ALTER TABLE transfer_package
    ADD COLUMN decided_by      VARCHAR(255),
    ADD COLUMN decided_at      TIMESTAMPTZ,
    ADD COLUMN decision_reason VARCHAR(1000);

ALTER TABLE transfer_package DROP CONSTRAINT ck_transfer_package_status;
ALTER TABLE transfer_package ADD CONSTRAINT ck_transfer_package_status
    CHECK (status IN ('PENDING_APPROVAL', 'APPROVED', 'REJECTED'));

-- Who decided and when is set exactly when the package is decided; a rejection always has a reason.
ALTER TABLE transfer_package ADD CONSTRAINT ck_transfer_package_decision CHECK (
    (status = 'PENDING_APPROVAL' AND decided_by IS NULL AND decided_at IS NULL AND decision_reason IS NULL)
    OR (status = 'APPROVED' AND decided_by IS NOT NULL AND decided_at IS NOT NULL)
    OR (status = 'REJECTED' AND decided_by IS NOT NULL AND decided_at IS NOT NULL AND decision_reason IS NOT NULL));

-- A rejected package reopens the investigation; once it is closed again, a new package can be prepared.
-- So "one package per case" now only counts packages that were not rejected.
ALTER TABLE transfer_package DROP CONSTRAINT uk_transfer_package_case;
CREATE UNIQUE INDEX ux_transfer_package_active_case ON transfer_package (candidate_match_id)
    WHERE status <> 'REJECTED';
CREATE INDEX ix_transfer_package_case ON transfer_package (candidate_match_id, id DESC);

-- Messages for staff inside Notify, newest first. NTF-33 writes one when a manager decides a transfer.
CREATE TABLE staff_notification (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    recipient           VARCHAR(255)  NOT NULL,
    kind                VARCHAR(30)   NOT NULL,
    message             VARCHAR(1500) NOT NULL,
    link                VARCHAR(200),
    created_at          TIMESTAMPTZ   NOT NULL,
    read_at             TIMESTAMPTZ,
    CONSTRAINT ck_staff_notification_kind CHECK (kind IN ('TRANSFER_APPROVED', 'TRANSFER_REJECTED'))
);

CREATE INDEX ix_staff_notification_recipient ON staff_notification (recipient, created_at DESC, id DESC);
