-- NTF-44: collected public obituary notices, searched by name to find candidate records.
-- NTF-48 (collect notices on a schedule) fills this table; until then only dev sample data exists.
CREATE TABLE obituary_notice (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    full_name    VARCHAR(200)   NOT NULL,
    -- Lower-case name without accents, hyphens or apostrophes, so "celine tremblay" finds
    -- "Céline Tremblay" and "marc andre" finds "Marc-André". NoticeSearchService.normalize matches it.
    search_name  VARCHAR(200)   GENERATED ALWAYS AS (lower(translate(full_name,
                     'ÀÂÄÁÃÉÈÊËÍÎÏÌÓÔÖÒÕÚÙÛÜÇÑàâäáãéèêëíîïìóôöòõúùûüçñ-''’',
                     'AAAAAEEEEIIIIOOOOOUUUUCNaaaaaeeeeiiiiooooouuuucn '))) STORED,
    birth_year   INTEGER,
    death_date   DATE           NOT NULL,
    city         VARCHAR(120),
    newspaper    VARCHAR(120)   NOT NULL,
    published_on DATE           NOT NULL,
    notice_text  VARCHAR(20000) NOT NULL,
    source_url   VARCHAR(500),
    collected_at TIMESTAMPTZ    NOT NULL,
    CONSTRAINT ck_obituary_notice_birth_year CHECK (birth_year IS NULL OR birth_year BETWEEN 1850 AND 2100),
    CONSTRAINT ck_obituary_notice_source_url CHECK (source_url IS NULL OR source_url LIKE 'https://%')
);

CREATE INDEX ix_obituary_notice_death_date ON obituary_notice (death_date DESC, id DESC);
