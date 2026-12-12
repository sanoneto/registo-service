CREATE TABLE registos.training_ai_daily_quota (
    quota_day date NOT NULL,
    quota_scope varchar(64) NOT NULL,
    attempts integer NOT NULL CHECK (attempts >= 0),
    tokens integer NOT NULL CHECK (tokens >= 0),
    PRIMARY KEY (quota_day, quota_scope)
);
