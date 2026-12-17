\set ON_ERROR_STOP on
BEGIN;
-- Supply the two actual login roles via psql -v. Never use a shared runtime account.
SELECT :'auth_role' <> :'registo_role' AND
       has_function_privilege(:'registo_role','registos.lookup_training_session(text)','EXECUTE') AND
       NOT has_column_privilege(:'registo_role','auth.tb_users','password','SELECT') AND
       NOT has_column_privilege(:'registo_role','security.jwt_token_users','token','SELECT')
       AS safe_roles \gset
\if :safe_roles
GRANT EXECUTE ON FUNCTION registos.read_own_profile(uuid,text) TO :"registo_role";
GRANT SELECT, INSERT, UPDATE, DELETE ON auth.user_profile_images TO :"auth_role";
SELECT format('GRANT USAGE ON SEQUENCE %s TO %I', seq::regclass, :'auth_role')
FROM (SELECT pg_get_serial_sequence('auth.user_profile_images','id') AS seq) s
WHERE seq IS NOT NULL \gexec
COMMIT;
\else
DO $ BEGIN RAISE EXCEPTION 'Invalid runtime roles or unsafe account/session access'; END $;
\endif
