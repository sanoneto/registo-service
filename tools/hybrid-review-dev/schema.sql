\set ON_ERROR_STOP on
BEGIN;
DO $$ BEGIN IF current_database()<>'proact_lab' THEN RAISE EXCEPTION 'DEV only'; END IF; END $$;
CREATE SCHEMA IF NOT EXISTS hybrid_review_dev;
REVOKE ALL ON SCHEMA hybrid_review_dev FROM PUBLIC;
CREATE TABLE IF NOT EXISTS hybrid_review_dev.cards (
 batch text NOT NULL, item text NOT NULL, document jsonb NOT NULL,
 PRIMARY KEY(batch,item), CHECK(document->>'reviewKey'=item)
);
CREATE TABLE IF NOT EXISTS hybrid_review_dev.events (
 batch text NOT NULL, item text NOT NULL, revision integer NOT NULL CHECK(revision>0),
 status text NOT NULL CHECK(status IN ('Aprovada','Corrigida','Rejeitada')),
 fields jsonb NOT NULL, note text NOT NULL CHECK(length(trim(note)) BETWEEN 1 AND 600),
 reviewer text NOT NULL, changed text[] NOT NULL, recorded_at timestamptz NOT NULL DEFAULT clock_timestamp(),
 PRIMARY KEY(batch,item,revision), FOREIGN KEY(batch,item) REFERENCES hybrid_review_dev.cards(batch,item)
);
DO $$ BEGIN IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname='hybrid_review30_dev') THEN CREATE ROLE hybrid_review30_dev LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT; END IF; END $$;
GRANT USAGE ON SCHEMA hybrid_review_dev TO hybrid_review30_dev;
GRANT SELECT ON hybrid_review_dev.cards,hybrid_review_dev.events TO hybrid_review30_dev;
GRANT INSERT(batch,item,revision,status,fields,note,reviewer,changed) ON hybrid_review_dev.events TO hybrid_review30_dev;
COMMIT;