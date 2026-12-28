CREATE TABLE registos.nutrition_invite (
 owner_id uuid PRIMARY KEY, approved_at timestamptz NOT NULL DEFAULT now(),
 accepted_at timestamptz, notice text, revoked_at timestamptz,
 CHECK ((accepted_at IS NULL) = (notice IS NULL))
);
CREATE TABLE registos.nutrition_pilot_usage (
 owner_id uuid NOT NULL REFERENCES registos.nutrition_invite,
 request_id uuid NOT NULL, reserved_at timestamptz NOT NULL, notice text NOT NULL,
 reserved_micro integer NOT NULL DEFAULT 5000 CHECK (reserved_micro = 5000),
 measured_micro bigint CHECK (measured_micro > 0), breach boolean NOT NULL DEFAULT false,
 PRIMARY KEY (owner_id,request_id)
);
CREATE INDEX nutrition_pilot_window ON registos.nutrition_pilot_usage(reserved_at);

-- Active proof stays on the invitation. Each withdrawal closes a distinct period.
CREATE TABLE registos.nutrition_consent_proof (
 proof_id uuid PRIMARY KEY DEFAULT gen_random_uuid(), owner_id uuid NOT NULL,
 accepted_at timestamptz NOT NULL, notice text NOT NULL, withdrawn_at timestamptz NOT NULL
);
CREATE INDEX nutrition_proof_expiry ON registos.nutrition_consent_proof(withdrawn_at);

-- No request identifiers in counters retained across the 30-day boundary.
CREATE TABLE registos.nutrition_month_count (
 owner_id uuid PRIMARY KEY, month_start timestamptz NOT NULL,
 used integer NOT NULL CHECK (used > 0)
);
CREATE TABLE registos.nutrition_budget_tail (
 bucket_end timestamptz PRIMARY KEY, held bigint NOT NULL CHECK (held > 0)
);
CREATE TABLE registos.nutrition_budget_stop (
 stopped boolean PRIMARY KEY CHECK (stopped)
);
