-- Executar com ON_ERROR_STOP. Qualquer divergência bloqueia a entrega.
BEGIN READ ONLY;
DO $gate$
DECLARE r text;
BEGIN
 IF NOT EXISTS (SELECT FROM rc39.flyway_schema_history WHERE version='40' AND checksum=2096510569 AND success)
 OR NOT EXISTS (SELECT FROM rc39.flyway_schema_history WHERE version='39' AND type='BASELINE' AND success)
 OR NOT EXISTS (SELECT FROM rc39.flyway_schema_history WHERE version='41' AND checksum=1051322427 AND success)
 OR NOT EXISTS (SELECT FROM rc39.flyway_schema_history WHERE version='42' AND checksum=754844896 AND success)
 OR NOT EXISTS (SELECT FROM rc39.flyway_schema_history WHERE version='43' AND checksum=-325439095 AND success)
 OR (SELECT count(*) FROM rc39.flyway_schema_history)<>6
 OR EXISTS (SELECT FROM pg_roles WHERE rolname IN ('rc39_views','rc39_migrate','pa_horas_ddl') AND rolcanlogin)
 OR pg_has_role('rc39_migrate','rc39_views','MEMBER')
 OR has_schema_privilege('rc39_views','registos','CREATE')
 OR has_schema_privilege('rc39_migrate','registos','CREATE')
 OR has_table_privilege('rc39_migrate','public.orcamentos_mensais','TRIGGER')
 OR has_table_privilege('pa_horas_backend','public.orcamentos_mensais','TRIGGER')
 OR has_schema_privilege('pa_horas_backend','registos','CREATE')
 OR EXISTS(SELECT FROM rc39.flyway_schema_history WHERE NOT success)
 OR EXISTS(SELECT FROM pg_roles WHERE rolname IN ('pa_horas_backend','rc39_migrate') AND (rolsuper OR rolcreaterole OR rolcreatedb OR rolbypassrls))
 OR NOT EXISTS(SELECT FROM proact_release.flyway_schema_history WHERE version='1' AND script='V1__verificar_legado_producao.sql' AND checksum=104023604 AND success)
 OR NOT EXISTS(SELECT FROM proact_release.flyway_schema_history WHERE version='39' AND checksum=1854772930 AND success)
 OR (SELECT count(*) FROM proact_release.flyway_schema_history)<>32
 OR EXISTS(SELECT FROM proact_release.flyway_schema_history WHERE NOT success)
 OR NOT EXISTS (SELECT FROM rc39.flyway_schema_history WHERE version='44' AND script='V44__orcamento_premium.sql' AND checksum=214628195 AND success)
 OR has_table_privilege('pa_horas_backend','registos.orcamento_versoes','UPDATE,DELETE,TRUNCATE')
 OR has_table_privilege('pa_horas_backend','registos.orcamento_catalogo_fontes','UPDATE,DELETE,TRUNCATE')
 OR NOT EXISTS(SELECT FROM pg_trigger WHERE tgrelid='public.orcamentos_mensais'::regclass AND tgname='orcamento_historico' AND tgenabled='O')
 OR (SELECT count(*) FROM registos.orcamento_catalogo_nif)<>325
 OR (SELECT count(*) FROM registos.orcamento_catalogo_fontes)<>325
 THEN RAISE EXCEPTION 'Linha DEV ou permissões divergentes'; END IF;
 FOREACH r IN ARRAY ARRAY['pa_horas_auth','pa_horas_billing','pa_horas_backend','pa_horas_email','rc39_views','rc39_migrate'] LOOP
  IF has_table_privilege(r,'public.flyway_schema_history','INSERT,UPDATE,DELETE,TRUNCATE')
  OR has_table_privilege(r,'proact_release.flyway_schema_history','INSERT,UPDATE,DELETE,TRUNCATE')
  OR pg_has_role(r,'pa_horas_ddl','MEMBER')
  OR (r <> 'rc39_migrate' AND has_table_privilege(r,'rc39.flyway_schema_history','INSERT,UPDATE,DELETE,TRUNCATE'))
  THEN RAISE EXCEPTION 'Escrita indevida no histórico por %',r; END IF;
 END LOOP;
 IF (SELECT count(*) FROM pg_class WHERE oid IN ('registos.expired_module_trials'::regclass,'registos.dashboard_trial_companies'::regclass) AND relowner='rc39_views'::regrole)<>2
 OR EXISTS (
   WITH allowed(rel,col) AS (VALUES
    ('auth.tb_users','id'),('auth.tb_users','public_id'),
    ('auth.user_allowed_modules','user_id'),('auth.user_allowed_modules','module_name'),
    ('billing.tb_subscriptions','user_public_id'),('billing.tb_subscriptions','module_code'),
    ('billing.tb_subscriptions','plan_code'),('billing.tb_subscriptions','status'),('billing.tb_subscriptions','current_period_end'),
    ('billing.dashboard_trials','company_id'),('billing.dashboard_trials','started_at'),('billing.dashboard_subscriptions','company_id'),
    ('billing.dashboard_trials','account_id'),('billing.dashboard_trials','plan'),('billing.dashboard_trials','expires_at'),
    ('billing.dashboard_subscriptions','account_id'),('billing.dashboard_subscriptions','plan'),
    ('billing.dashboard_subscriptions','period_end'),('billing.dashboard_subscriptions','status'),
    ('registos.faturas_empresa','id'),('registos.faturas_empresa','denominacao'),('registos.faturas_empresa','subscricao_exigida')
   )
   SELECT FROM pg_attribute a JOIN pg_class c ON c.oid=a.attrelid JOIN pg_namespace n ON n.oid=c.relnamespace
   WHERE n.nspname IN ('auth','billing','registos') AND c.relkind IN ('r','p') AND a.attnum>0 AND NOT a.attisdropped
   AND (has_column_privilege('rc39_views',c.oid,a.attnum,'SELECT') <> EXISTS(SELECT FROM allowed WHERE rel=c.oid::regclass::text AND col=a.attname)
    OR has_column_privilege('rc39_views',c.oid,a.attnum,'INSERT,UPDATE,REFERENCES') OR has_table_privilege('rc39_views',c.oid,'DELETE,TRUNCATE'))
 ) THEN RAISE EXCEPTION 'Privilégios das vistas divergentes'; END IF;
 FOREACH r IN ARRAY ARRAY['pa_horas_auth','pa_horas_backend','pa_horas_billing','pa_horas_email'] LOOP
  IF pg_has_role(r,'rc39_views','MEMBER') OR pg_has_role(r,'rc39_migrate','MEMBER')
   OR (r<>'pa_horas_auth' AND has_any_column_privilege(r,'auth.user_allowed_modules','SELECT,INSERT,UPDATE'))
   OR (r<>'pa_horas_billing' AND has_any_column_privilege(r,'billing.tb_subscriptions','SELECT,INSERT,UPDATE'))
  THEN RAISE EXCEPTION 'Acesso direto indevido por %',r; END IF;
 END LOOP;
END $gate$;
SET LOCAL ROLE pa_horas_backend;
SELECT count(*)>=0 AS backend_ok FROM registos.expired_module_trials;
RESET ROLE;
SET LOCAL ROLE pa_horas_billing;
SELECT count(*)>=0 AS billing_ok FROM registos.dashboard_trial_companies;
ROLLBACK;
