-- Apenas PostgreSQL descartável em DEV. Não é uma migração de produção.
CREATE SCHEMA IF NOT EXISTS coach_local;

-- Only the isolated DEV operator can provision a positive age attestation.
CREATE TABLE IF NOT EXISTS coach_local.adult (
 account_key char(64) PRIMARY KEY,
 proof_id uuid NOT NULL UNIQUE,
 verified_until timestamp with time zone NOT NULL
);
CREATE TABLE IF NOT EXISTS coach_local.privacy_event (
 revision bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 account_key char(64) NOT NULL,
 notice varchar(40) NOT NULL,
 granted boolean NOT NULL,
 proof_id uuid,
 recorded_at timestamp with time zone NOT NULL,
 CHECK (granted = (proof_id IS NOT NULL))
);
CREATE INDEX IF NOT EXISTS coach_privacy_latest ON coach_local.privacy_event(account_key,revision DESC);
CREATE TABLE IF NOT EXISTS coach_local.privacy_lock (id int PRIMARY KEY);
INSERT INTO coach_local.privacy_lock SELECT 1 WHERE NOT EXISTS (SELECT 1 FROM coach_local.privacy_lock);
