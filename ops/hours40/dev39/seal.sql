BEGIN;
ALTER ROLE rc39_migrate NOLOGIN;
ALTER VIEW registos.expired_module_trials OWNER TO rc39_views;
ALTER VIEW registos.business_access OWNER TO rc39_views;
ALTER VIEW registos.commercial_expirations OWNER TO rc39_views;
ALTER VIEW registos.personal_access OWNER TO rc39_views;
GRANT USAGE,CREATE ON SCHEMA rc39 TO rc39_views;
ALTER VIEW rc39.vault_access OWNER TO rc39_views;
ALTER VIEW registos.individual_hours_access OWNER TO rc39_views;
REVOKE CREATE ON SCHEMA rc39 FROM rc39_views;
REVOKE REFERENCES(id) ON registos.faturas_empresa FROM rc39_migrate;
REVOKE rc39_views FROM rc39_migrate;
REVOKE CREATE ON SCHEMA registos FROM rc39_views;
-- USAGE is required by the self-referencing team constraint. This role has NOLOGIN.
REVOKE CREATE ON SCHEMA registos FROM rc39_migrate;
COMMIT;
