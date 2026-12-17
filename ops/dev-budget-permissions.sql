\set ON_ERROR_STOP on
BEGIN;
SELECT current_database() = :'expected_db'
 AND (:'expected_db', :'registo_role') IN (('horas_db','pa_horas_backend'),('proact_v1_dev','proact_registo_runtime'))
 AND NOT has_column_privilege(:'registo_role','security.jwt_token_users','token','SELECT')
 AND EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='public' AND table_name='orcamentos_mensais' AND column_name='id' AND is_identity='YES')
 AS safe_budget \gset
\if :safe_budget
GRANT SELECT, INSERT, UPDATE ON public.orcamentos_mensais TO :"registo_role";
COMMIT;
\else
ROLLBACK;
\quit
\endif
