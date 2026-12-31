CREATE SCHEMA coach_trial3104;
REVOKE ALL ON SCHEMA coach_trial3104 FROM PUBLIC;
CREATE TABLE coach_trial3104.attempt (
 scenario smallint PRIMARY KEY CHECK(scenario IN (1,5,21,22,23,24,35,40,41,42,43,44,45,56,57,59,60)),
 reserved_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
REVOKE ALL ON coach_trial3104.attempt FROM PUBLIC;
