-- Share only the subject of an active entitlement, never vault data.
CREATE VIEW rc39.vault_access AS
SELECT account_id FROM billing.dashboard_trials
WHERE (company_id IS NOT NULL OR plan='PROACT_PESSOAL') AND started_at<=now() AND expires_at>now()
UNION
SELECT account_id FROM billing.dashboard_subscriptions
WHERE plan IN ('PROACT_PESSOAL','PROACT_SUITE') AND status IN ('ACTIVE','TRIALING') AND period_end>now()
UNION
SELECT user_public_id FROM billing.tb_subscriptions
WHERE upper(coalesce(nullif(module_code,''),plan_code)) IN ('DASHBOARDS_UTILIDADES','SUITE_COMPLETA','PRO_MENSAL','PRO_ANUAL','PROACT_ALL_IN_ONE','PASSWORD_VAULT','COFRE_SENHAS','COFRE_DE_SENHAS')
AND (status='ACTIVE' OR (status='TRIALING' AND current_period_end>now()));
GRANT USAGE ON SCHEMA rc39 TO pa_horas_auth;
GRANT SELECT ON rc39.vault_access TO pa_horas_auth;

-- Preserve existing Time rights without transferring a Suite to another company.
CREATE VIEW registos.individual_hours_access AS
SELECT account_id FROM billing.dashboard_trials
WHERE plan='GESTAO_HORAS' AND company_id IS NULL AND started_at<=now() AND expires_at>now()
UNION
SELECT user_public_id FROM billing.tb_subscriptions
WHERE upper(coalesce(nullif(module_code,''),plan_code)) IN ('GESTAO_HORAS','SUITE_COMPLETA','PRO_MENSAL','PRO_ANUAL','PROACT_ALL_IN_ONE')
AND (status='ACTIVE' OR (status='TRIALING' AND current_period_end>now()))
UNION
SELECT u.public_id FROM auth.tb_users u JOIN auth.user_allowed_modules a ON a.user_id=u.id
WHERE a.module_name='Gestão de Horas' OR a.module_name LIKE 'Gestão de Horas:%';
GRANT SELECT ON registos.individual_hours_access TO pa_horas_backend;
