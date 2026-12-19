\set ON_ERROR_STOP on
SELECT has_function_privilege(:'registo_role','registos.read_own_profile(uuid,text)','EXECUTE')
    AND NOT has_function_privilege(:'auth_role','registos.read_own_profile(uuid,text)','EXECUTE')
    AND NOT has_column_privilege(:'registo_role','auth.tb_users','mfa_secret','SELECT')
    AND NOT has_column_privilege(:'registo_role','auth.tb_users','password','SELECT')
    AND NOT has_column_privilege(:'registo_role','security.jwt_token_users','token','SELECT')
    AND NOT has_table_privilege(:'registo_role','auth.user_profile_images','SELECT')
    AND has_table_privilege(:'auth_role','auth.user_profile_images','INSERT')
    AND has_table_privilege(:'auth_role','auth.user_profile_images','UPDATE')
    AND NOT EXISTS (SELECT 1 FROM auth.tb_projetos p LEFT JOIN auth.tb_users u
                    ON u.id=p.users_id AND u.username=p.username WHERE u.id IS NULL)
    AS verified \gset
\if :verified
BEGIN;
SET LOCAL ROLE :"registo_role";
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM registos.read_own_profile(gen_random_uuid(),repeat('0',64))) THEN
        RAISE EXCEPTION 'Profile returned without an active session';
    END IF;
END $$;
ROLLBACK;
\else
DO $$ BEGIN RAISE EXCEPTION 'Profile ownership or privilege check failed'; END $$;
\endif
