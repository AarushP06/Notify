-- NTF-44 has no execution history. Record successful staff queries and their returned
-- notice references; no query names, client records, review tables or report history.
CREATE TABLE notice_search_execution (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    performed_by VARCHAR(255) NOT NULL,
    executed_at TIMESTAMPTZ NOT NULL,
    source VARCHAR(120) NOT NULL,
    total_found INTEGER NOT NULL CHECK (total_found >= 0)
);
CREATE INDEX ix_notice_search_employee_time ON notice_search_execution (performed_by, executed_at, id);

-- Snapshot the minimal public fields returned, preserving traceability if notices change.
CREATE TABLE notice_search_result (
    search_id BIGINT NOT NULL REFERENCES notice_search_execution(id),
    notice_id BIGINT NOT NULL,
    full_name VARCHAR(200) NOT NULL,
    newspaper VARCHAR(120) NOT NULL,
    published_on DATE NOT NULL,
    PRIMARY KEY (search_id, notice_id)
);
