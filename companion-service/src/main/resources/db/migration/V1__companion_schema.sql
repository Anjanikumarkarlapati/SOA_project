CREATE SCHEMA IF NOT EXISTS companion_service;

CREATE TABLE IF NOT EXISTS companion_service.roznamcha_entries (
    id                VARCHAR(64)              PRIMARY KEY,
    farm_id           VARCHAR(64)              NOT NULL,
    owner_email       VARCHAR(320)             NOT NULL,
    category          VARCHAR(32)              NOT NULL,
    title             VARCHAR(160)             NOT NULL,
    details           VARCHAR(2000)            NOT NULL,
    soil_moisture_pct DOUBLE PRECISION,
    rain_mm           DOUBLE PRECISION,
    water_litres      DOUBLE PRECISION,
    signature         VARCHAR(80)              NOT NULL,
    recorded_at       TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at        TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_roznamcha_farm
    ON companion_service.roznamcha_entries (farm_id, recorded_at);

CREATE INDEX IF NOT EXISTS idx_roznamcha_owner
    ON companion_service.roznamcha_entries (owner_email);

CREATE TABLE IF NOT EXISTS companion_service.pmfby_evidence_packs (
    id          VARCHAR(64)              PRIMARY KEY,
    farm_id     VARCHAR(64)              NOT NULL,
    owner_email VARCHAR(320)             NOT NULL,
    crop_name   VARCHAR(80)              NOT NULL,
    loss_cause  VARCHAR(120)             NOT NULL,
    incident_at TIMESTAMP WITH TIME ZONE NOT NULL,
    deadline_at TIMESTAMP WITH TIME ZONE NOT NULL,
    latitude    DOUBLE PRECISION         NOT NULL,
    longitude   DOUBLE PRECISION         NOT NULL,
    media_ids   VARCHAR(2000)            NOT NULL,
    notes       VARCHAR(2000),
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_pmfby_farm
    ON companion_service.pmfby_evidence_packs (farm_id, created_at);

CREATE TABLE IF NOT EXISTS companion_service.truth_verifications (
    id            VARCHAR(64)              PRIMARY KEY,
    farm_id       VARCHAR(64)              NOT NULL,
    owner_email   VARCHAR(320)             NOT NULL,
    input_url     VARCHAR(1024),
    input_text    VARCHAR(2000),
    platform      VARCHAR(32)              NOT NULL,
    total_percent INTEGER                  NOT NULL,
    tier_label    VARCHAR(32)              NOT NULL,
    official_govt INTEGER                  NOT NULL,
    cross_source  INTEGER                  NOT NULL,
    recency       INTEGER                  NOT NULL,
    ground_safety INTEGER                  NOT NULL,
    scam_risk     BOOLEAN                  NOT NULL DEFAULT FALSE,
    warnings      VARCHAR(2000),
    verified_at   TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_truth_farm
    ON companion_service.truth_verifications (farm_id, verified_at);

CREATE TABLE IF NOT EXISTS companion_service.farmer_preferences (
    farm_id                 VARCHAR(64)              PRIMARY KEY,
    owner_email             VARCHAR(320)             NOT NULL,
    farmer_mode             VARCHAR(16)              NOT NULL,
    language_code           VARCHAR(12)              NOT NULL,
    state_code              VARCHAR(10)              NOT NULL,
    district_name           VARCHAR(80)              NOT NULL,
    mandal_or_block         VARCHAR(80),
    latitude                DOUBLE PRECISION,
    longitude               DOUBLE PRECISION,
    input_cost_per_acre     DOUBLE PRECISION,
    expected_yield_quintals DOUBLE PRECISION,
    transport_per_quintal   DOUBLE PRECISION,
    agristack_checklist_json VARCHAR(2000),
    updated_at              TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_pref_owner
    ON companion_service.farmer_preferences (owner_email);
