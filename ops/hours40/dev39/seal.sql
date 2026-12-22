BEGIN;
ALTER ROLE rc39_migrate NOLOGIN;
ALTER VIEW registos.expired_module_trials OWNER TO rc39_views;
REVOKE rc39_views FROM rc39_migrate;
REVOKE CREATE ON SCHEMA registos FROM rc39_views;
REVOKE USAGE,CREATE ON SCHEMA registos FROM rc39_migrate;
COMMIT;
