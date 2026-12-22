-- Apenas laboratório DEV. Executar como administrador local após verificar a V39.
BEGIN;
CREATE ROLE rc39_views NOLOGIN NOINHERIT;
CREATE ROLE rc39_migrate LOGIN NOINHERIT;
CREATE SCHEMA rc39 AUTHORIZATION rc39_migrate;
GRANT USAGE ON SCHEMA auth,billing,registos TO rc39_views;
GRANT SELECT (user_id,module_name) ON auth.user_allowed_modules TO rc39_views;
GRANT SELECT (user_public_id,module_code,plan_code,status,current_period_end) ON billing.tb_subscriptions TO rc39_views;
-- Dependências que o proprietário antigo já podia ler. Limitar também por coluna.
GRANT SELECT (id,public_id) ON auth.tb_users TO rc39_views;
GRANT SELECT (account_id,plan,expires_at) ON billing.dashboard_trials TO rc39_views;
GRANT SELECT (account_id,plan,period_end,status) ON billing.dashboard_subscriptions TO rc39_views;
GRANT SELECT (id,denominacao,subscricao_exigida) ON registos.faturas_empresa TO rc39_views;
GRANT SELECT (company_id,started_at) ON billing.dashboard_trials TO rc39_views;
GRANT SELECT (company_id) ON billing.dashboard_subscriptions TO rc39_views;
GRANT REFERENCES(id) ON registos.faturas_empresa TO rc39_migrate;
GRANT CREATE ON SCHEMA registos TO rc39_views;
ALTER VIEW registos.dashboard_trial_companies OWNER TO rc39_views;
GRANT rc39_views TO rc39_migrate WITH INHERIT TRUE;
GRANT USAGE,CREATE ON SCHEMA registos TO rc39_migrate;
COMMIT;
