CREATE TABLE IF NOT EXISTS training_guide_progress (
    username VARCHAR(255) NOT NULL,
    exercise_id VARCHAR(80) NOT NULL,
    PRIMARY KEY (username, exercise_id)
);
