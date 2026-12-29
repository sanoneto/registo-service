-- psql -X -v ON_ERROR_STOP=1 -f nutrition-preflight.sql
-- Leitura exclusiva. Executar na base autorizada antes da primeira aplicação.
BEGIN READ ONLY;
SET LOCAL statement_timeout = '10s';
DO $gate$
BEGIN
 IF NOT EXISTS (SELECT 1 FROM registos.flyway_schema_history
                 WHERE version='48.1' AND checksum=153725437 AND success)
 OR NOT EXISTS (SELECT 1 FROM registos.flyway_schema_history
                 WHERE version='49' AND checksum=-310373633 AND success AND type='SQL') THEN
   RAISE EXCEPTION 'Par V48.1/V49 ausente, simulado ou divergente. Reconciliar a revisão aprovada.';
 END IF;
 IF EXISTS (SELECT 1 FROM registos.flyway_schema_history
             WHERE NOT success OR version ~ '^(50|51|52)([._]|$)')
 OR (SELECT version FROM registos.flyway_schema_history
     WHERE success AND version IS NOT NULL ORDER BY installed_rank DESC LIMIT 1) IS DISTINCT FROM '49' THEN
   RAISE EXCEPTION 'Histórico divergente ou versão ocupada. Não executar V51/V52.';
 END IF;
 IF EXISTS (SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
             WHERE n.nspname='registos' AND c.relname IN
             ('nutrition_meal','nutrition_ai_request','nutrition_request_time','nutrition_quota_lock',
              'nutrition_water_log','nutrition_water_owner','nutrition_plus_dev','nutrition_meter_dev',
              'nutrition_meter_day','nutrition_meter_subject')) THEN
   RAISE EXCEPTION 'Colisão de objetos Nutrition.';
 END IF;
END
$gate$;
ROLLBACK;
