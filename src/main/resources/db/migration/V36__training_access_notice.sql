CREATE TABLE registos.training_access_notice (
    plan_id uuid NOT NULL,
    valid_until timestamptz NOT NULL,
    days_before smallint NOT NULL CHECK (days_before IN (0,1,5)),
    claimed_at timestamptz NOT NULL DEFAULT current_timestamp,
    PRIMARY KEY (plan_id,valid_until,days_before)
);
REVOKE ALL ON registos.training_access_notice FROM PUBLIC;
DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='proact_registo_runtime') THEN
        GRANT SELECT, INSERT ON registos.training_access_notice TO proact_registo_runtime;
    END IF;
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='pa_horas_backend') THEN
        GRANT SELECT, INSERT ON registos.training_access_notice TO pa_horas_backend;
    END IF;
END $$;
