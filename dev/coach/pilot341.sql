-- Disposable DEV only. No Flyway registration, production grants or automatic funding.
CREATE SCHEMA IF NOT EXISTS coach_pilot;
REVOKE ALL ON SCHEMA coach_pilot FROM PUBLIC;
CREATE TABLE IF NOT EXISTS coach_pilot.budget (
    pilot uuid PRIMARY KEY,
    ceiling integer NOT NULL DEFAULT 0 CHECK (ceiling BETWEEN 0 AND 1000000),
    expires_at timestamptz NOT NULL,
    stopped boolean NOT NULL DEFAULT true
);
CREATE TABLE IF NOT EXISTS coach_pilot.reservation (
    pilot uuid NOT NULL REFERENCES coach_pilot.budget,
    command uuid NOT NULL,
    fixture text NOT NULL CHECK (fixture IN ('SINGLE','SHORT','FULL')),
    state text NOT NULL CHECK (state IN ('HELD','DONE','UNKNOWN')),
    amount integer NOT NULL CHECK (amount BETWEEN 1 AND 2500),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (pilot,command),
    CHECK (state='DONE' OR amount=2500)
);
CREATE UNIQUE INDEX IF NOT EXISTS one_pending_per_pilot
    ON coach_pilot.reservation(pilot) WHERE state IN ('HELD','UNKNOWN');
