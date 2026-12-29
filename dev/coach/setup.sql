-- Only in a disposable DEV database. Never scanned by Flyway.
CREATE SCHEMA IF NOT EXISTS coach_sim;
CREATE TABLE IF NOT EXISTS coach_sim.requests (
 account_key char(64) NOT NULL, command uuid NOT NULL, fingerprint char(64) NOT NULL,
 created_at timestamptz NOT NULL, amount integer NOT NULL CHECK(amount BETWEEN 0 AND 2000),
 state text NOT NULL CHECK(state IN ('HELD','DONE','UNKNOWN','INVALID')),
 PRIMARY KEY(account_key,command)
);
CREATE INDEX IF NOT EXISTS coach_sim_created ON coach_sim.requests(created_at);
