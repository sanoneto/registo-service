DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'proact_registo_runtime') THEN
        GRANT SELECT, INSERT, UPDATE ON registos.hours_commercial TO proact_registo_runtime;
    END IF;
END $$;
