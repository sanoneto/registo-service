-- Laboratório DEV isolado. Não executar em produção.
CREATE TABLE IF NOT EXISTS registos.cert47_ai_attempt (
 command_id uuid PRIMARY KEY,
 created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
 input_cap int NOT NULL CHECK (input_cap BETWEEN 1 AND 10000),
 output_cap int NOT NULL CHECK (output_cap BETWEEN 1 AND 2000),
 reserved_nusd bigint NOT NULL CHECK (reserved_nusd = input_cap*750 + output_cap*3750),
 status text NOT NULL DEFAULT 'RESERVED' CHECK (status IN ('RESERVED','SETTLED','UNKNOWN','TIMEOUT','FAILED','OVERRUN')),
 input_tokens int, output_tokens int, actual_nusd bigint, latency_ms bigint,
 CHECK (actual_nusd IS NULL OR actual_nusd = input_tokens*750::bigint + output_tokens*3750::bigint)
);
