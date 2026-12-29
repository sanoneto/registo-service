CREATE TABLE registos.nutrition_plus_dev (
 owner_id uuid PRIMARY KEY, cycle date NOT NULL, active boolean NOT NULL,
 consent_at timestamptz, revision bigint NOT NULL,
 CHECK (active OR consent_at IS NULL)
);
CREATE TABLE registos.nutrition_meter_dev (
 id uuid PRIMARY KEY, subject_key varchar(64) NOT NULL, usage_day date NOT NULL,
 reserved_eur numeric(12,6) NOT NULL CHECK (reserved_eur >= 0)
);
CREATE INDEX nutrition_meter_day ON registos.nutrition_meter_dev(usage_day);
CREATE INDEX nutrition_meter_subject ON registos.nutrition_meter_dev(subject_key,usage_day);
