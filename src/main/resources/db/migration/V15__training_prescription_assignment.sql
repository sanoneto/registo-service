-- New prescriptions only. Never confers historical or financial access.
CREATE TABLE registos.training_prescription_assignment (
 specialist_id uuid NOT NULL,
 practitioner_id uuid NOT NULL,
 granted_at timestamptz NOT NULL DEFAULT current_timestamp,
 recorded_by text NOT NULL DEFAULT current_user,
 evidence text NOT NULL CHECK (length(trim(evidence)) > 0),
 revoked_at timestamptz,
 PRIMARY KEY (specialist_id, practitioner_id, granted_at),
 CHECK (specialist_id <> practitioner_id),
 CHECK (revoked_at IS NULL OR revoked_at >= granted_at)
);
CREATE UNIQUE INDEX training_prescription_active ON registos.training_prescription_assignment
 (specialist_id, practitioner_id) WHERE revoked_at IS NULL;
REVOKE ALL ON registos.training_prescription_assignment FROM PUBLIC;
DO $$
BEGIN
 IF EXISTS (SELECT FROM pg_roles WHERE rolname='pa_horas_backend') THEN
   REVOKE ALL ON registos.training_prescription_assignment FROM pa_horas_backend;
   GRANT SELECT (specialist_id,practitioner_id,granted_at,revoked_at)
     ON registos.training_prescription_assignment TO pa_horas_backend;
 END IF;
END $$;
