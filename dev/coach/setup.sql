-- Only in a disposable DEV database. Never scanned by Flyway.
CREATE SCHEMA IF NOT EXISTS coach_sim;
CREATE TABLE IF NOT EXISTS coach_sim.requests (
 account_key char(64) NOT NULL, command uuid NOT NULL, fingerprint char(64) NOT NULL,
 created_at timestamptz NOT NULL, amount integer NOT NULL CHECK(amount BETWEEN 0 AND 2000),
 state text NOT NULL CHECK(state IN ('HELD','DONE','UNKNOWN','INVALID')),
 PRIMARY KEY(account_key,command)
);
CREATE INDEX IF NOT EXISTS coach_sim_created ON coach_sim.requests(created_at);

-- Only the isolated DEV operator can provision a positive age attestation.
CREATE TABLE IF NOT EXISTS coach_sim.adult (
 account_key char(64) PRIMARY KEY,
 proof_id uuid NOT NULL UNIQUE,
 verified_until timestamp with time zone NOT NULL
);
CREATE TABLE IF NOT EXISTS coach_sim.privacy_event (
 revision bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 account_key char(64) NOT NULL,
 notice varchar(40) NOT NULL,
 granted boolean NOT NULL,
 proof_id uuid,
 recorded_at timestamp with time zone NOT NULL,
 CHECK (granted = (proof_id IS NOT NULL))
);
CREATE INDEX IF NOT EXISTS coach_privacy_latest ON coach_sim.privacy_event(account_key,revision DESC);
CREATE TABLE IF NOT EXISTS coach_sim.privacy_lock (id int PRIMARY KEY);
INSERT INTO coach_sim.privacy_lock SELECT 1 WHERE NOT EXISTS (SELECT 1 FROM coach_sim.privacy_lock);
