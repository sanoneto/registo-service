CREATE TABLE training_workout_session (
    username TEXT NOT NULL,
    plan_id UUID NOT NULL,
    plan_day VARCHAR(120) NOT NULL,
    revision INTEGER NOT NULL CHECK (revision > 0),
    history JSONB NOT NULL,
    PRIMARY KEY (username, plan_id, plan_day)
);
