-- Synthetic rows in the real migrated schema; each test rolls its transaction back.
INSERT INTO obituary_notice (id, full_name, death_date, newspaper, published_on, notice_text, source_url, collected_at)
OVERRIDING SYSTEM VALUE VALUES (37001, 'Fictional Avery Example', '2026-12-10', 'Fixture publisher',
    '2026-12-10', 'Fictional notice', 'https://example.com/ntf37-fixture', '2026-12-10T12:00:00Z');

INSERT INTO client_record (id, policy_number, full_name, birth_date, city, policy_status) VALUES
    ('00000000-0000-0000-0000-000000003701', 'NTF37-001', 'Fictional Avery Example', '1950-01-01', 'Sample city', 'ACTIVE'),
    ('00000000-0000-0000-0000-000000003702', 'NTF37-002', 'Fictional Second Example', '1951-01-01', 'Sample city', 'ACTIVE');

INSERT INTO candidate_match (id, case_number, obituary_notice_id, client_record_id, score, status, created_at) VALUES
    ('00000000-0000-0000-0000-000000003711', 37011, 37001, '00000000-0000-0000-0000-000000003701', 90, 'PENDING', '2026-12-10T12:00:00Z'),
    ('00000000-0000-0000-0000-000000003712', 37012, 37001, '00000000-0000-0000-0000-000000003702', 60, 'PENDING', '2026-12-10T12:00:00Z');

INSERT INTO review_record (candidate_match_id, status, created_at, updated_at, version) VALUES
    ('00000000-0000-0000-0000-000000003711', 'IN_REVIEW', '2026-12-10T12:00:00Z', '2026-12-10T12:00:00Z', 0);
