-- Explicit, revocable historical read evidence. No inference from live usernames.
CREATE TABLE registos.legacy_plan_read (
    plan_id uuid NOT NULL REFERENCES registos.planos(id),
    reader_id uuid NOT NULL,
    reader_kind varchar(12) NOT NULL CHECK (reader_kind IN ('OWNER','SPECIALIST')),
    original_name text NOT NULL CHECK (length(trim(original_name)) > 0),
    original_link text NOT NULL,
    evidence text NOT NULL CHECK (length(trim(evidence)) > 0),
    recorded_by text NOT NULL DEFAULT current_user,
    recorded_at timestamptz NOT NULL DEFAULT now(),
    revoked_at timestamptz,
    PRIMARY KEY (plan_id, reader_id, reader_kind)
);
REVOKE ALL ON registos.legacy_plan_read FROM PUBLIC;
