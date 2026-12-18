-- Quiz Master schema v7: individual creators.
-- Phase 5 (workload 20261218-0008). Never edit this file after it has been applied.
-- A creator is an organisation of type INDIVIDUAL (already allowed by V2) with one CREATOR membership.

-- Media owner: NULL = platform admin library (unchanged), set = uploaded by that creator workspace.
ALTER TABLE media_asset ADD COLUMN organisation_id BIGINT REFERENCES organisation (id);
CREATE INDEX idx_media_asset_org ON media_asset (organisation_id, id) WHERE organisation_id IS NOT NULL;

CREATE TABLE creator_profile (
    organisation_id BIGINT       PRIMARY KEY REFERENCES organisation (id),
    display_name    VARCHAR(100) NOT NULL,
    bio             VARCHAR(1000),
    photo_key       VARCHAR(200) REFERENCES media_asset (storage_key),
    qualifications  VARCHAR(500),
    subjects        TEXT,                -- JSON array, at most 10 tags of at most 40 characters
    website_url     VARCHAR(255),
    youtube_url     VARCHAR(255),
    linkedin_url    VARCHAR(255),
    slug_changed_at TIMESTAMPTZ,         -- NULL until the creator changes the public link for the first time
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Old public links: they redirect to the creator's current link and can never be taken by another creator.
CREATE TABLE creator_slug_history (
    old_slug        VARCHAR(40) PRIMARY KEY,
    organisation_id BIGINT      NOT NULL REFERENCES organisation (id),
    changed_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_creator_slug_history_org ON creator_slug_history (organisation_id);

-- One person owns at most one creator workspace (the service answers 409 ALREADY_CREATOR first; this is the safety net).
CREATE UNIQUE INDEX ux_membership_one_creator ON membership (user_id) WHERE role = 'CREATOR';
