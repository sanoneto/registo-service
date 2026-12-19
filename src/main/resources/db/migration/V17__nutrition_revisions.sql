-- Independent grant, provisioned only after a documented professional registration check.
CREATE TABLE registos.nutrition_clearance (
 professional uuid PRIMARY KEY,
 evidence_ref text NOT NULL CHECK (length(trim(evidence_ref))>0),
 verified_by uuid NOT NULL CHECK (verified_by<>professional),
 verified_at timestamptz NOT NULL DEFAULT current_timestamp,
 valid_until timestamptz NOT NULL,
 revoked_at timestamptz
);
CREATE TABLE registos.nutrition_revision (
 id uuid PRIMARY KEY,
 plan_id uuid NOT NULL REFERENCES registos.planos(id),
 version integer NOT NULL CHECK(version>0),
 author uuid NOT NULL,
 subject text,
 recorded_at timestamptz NOT NULL,
 status varchar(12) NOT NULL CHECK(status IN ('DRAFT','VALIDATED','PUBLISHED')),
 payload jsonb NOT NULL,
 UNIQUE(plan_id, version)
);
REVOKE ALL ON registos.nutrition_clearance,registos.nutrition_revision FROM PUBLIC;
DO $$
BEGIN
 IF EXISTS (SELECT FROM pg_roles WHERE rolname='pa_horas_backend') THEN
 GRANT SELECT (professional,verified_at,valid_until,revoked_at) ON registos.nutrition_clearance TO pa_horas_backend;
 GRANT SELECT, INSERT ON registos.nutrition_revision TO pa_horas_backend;
 END IF;
END $$;
