-- Fail closed on an unmanaged prototype schema. Never import simulator consents.
CREATE SCHEMA coach_local;
REVOKE ALL ON SCHEMA coach_local FROM PUBLIC;
CREATE TABLE coach_local.adult (
 account_key char(64) PRIMARY KEY,
 proof_id uuid NOT NULL UNIQUE,
 verified_until timestamp with time zone NOT NULL
);
CREATE TABLE coach_local.privacy_event (
 revision bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 account_key char(64) NOT NULL,
 notice varchar(40) NOT NULL,
 granted boolean NOT NULL,
 proof_id uuid,
 recorded_at timestamp with time zone NOT NULL,
 CHECK (granted = (proof_id IS NOT NULL))
);
CREATE INDEX coach_privacy_latest ON coach_local.privacy_event(account_key,revision DESC);
CREATE TABLE coach_local.privacy_lock (id int PRIMARY KEY CHECK(id=1));
INSERT INTO coach_local.privacy_lock VALUES (1);


REVOKE ALL ON ALL TABLES IN SCHEMA coach_local FROM PUBLIC;
REVOKE ALL ON ALL SEQUENCES IN SCHEMA coach_local FROM PUBLIC;
DO $$
BEGIN
 IF EXISTS (SELECT FROM pg_roles WHERE rolname='pa_horas_backend') THEN
   GRANT USAGE ON SCHEMA coach_local TO pa_horas_backend;
   GRANT SELECT, DELETE ON coach_local.adult TO pa_horas_backend;
   GRANT SELECT, INSERT, DELETE ON coach_local.privacy_event TO pa_horas_backend;
   GRANT USAGE ON SEQUENCE coach_local.privacy_event_revision_seq TO pa_horas_backend;
   GRANT SELECT, UPDATE ON coach_local.privacy_lock TO pa_horas_backend;
 END IF;
END $$;
