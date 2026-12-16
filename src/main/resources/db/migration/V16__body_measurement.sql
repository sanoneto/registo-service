CREATE TABLE registos.body_measurement (
 id uuid PRIMARY KEY,
 practitioner uuid NOT NULL,
 recorder uuid NOT NULL,
 measured_on date NOT NULL,
 registered_at timestamptz NOT NULL DEFAULT current_timestamp,
 report jsonb NOT NULL,
 fingerprint varchar(64) NOT NULL,
 UNIQUE (practitioner, recorder, measured_on, fingerprint)
);
CREATE INDEX body_measurement_series ON registos.body_measurement(practitioner, measured_on DESC);
REVOKE ALL ON registos.body_measurement FROM PUBLIC;
DO $$
BEGIN
 IF EXISTS (SELECT FROM pg_roles WHERE rolname='pa_horas_backend') THEN
   GRANT SELECT, INSERT ON registos.body_measurement TO pa_horas_backend;
 END IF;
END $$;
