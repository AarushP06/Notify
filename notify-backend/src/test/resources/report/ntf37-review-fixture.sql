-- Isolated Testcontainers contract fixture only. Not an application migration or NTF-46 schema.
CREATE TABLE ntf37_review_fixture (
    reference VARCHAR(50) PRIMARY KEY,
    search_id BIGINT NOT NULL,
    performed_by VARCHAR(255) NOT NULL,
    match_reference VARCHAR(50) NOT NULL,
    synthetic_client_reference VARCHAR(50) NOT NULL,
    reviewed_at TIMESTAMPTZ,
    outcome VARCHAR(50)
);
