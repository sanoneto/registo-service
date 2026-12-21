CREATE OR REPLACE VIEW registos.dashboard_trial_companies AS
SELECT id, denominacao, NOT subscricao_exigida AS fiscal_granted
FROM registos.faturas_empresa;

-- Only expose decisions, never invoices, Stripe identifiers or session data.
CREATE VIEW registos.expired_module_trials AS
WITH modules(plan, label, legacy_code) AS (VALUES
    ('GESTAO_HORAS', 'Gestão de Horas', 'GESTAO_HORAS'),
    ('PLANOS_TREINOS', 'Planos e Treinos', 'PLANOS_TREINOS'),
    ('AGENDA', 'Agenda', 'AGENDA'),
    ('PROACT_PESSOAL', 'Dashboards', 'DASHBOARDS_UTILIDADES')
), periods AS (
    SELECT account_id, CASE WHEN plan = 'PROACT_SUITE' THEN 'PROACT_PESSOAL' ELSE plan END AS plan,
           expires_at AS ends_at
    FROM billing.dashboard_trials
    UNION ALL
    SELECT account_id, 'PROACT_PESSOAL', period_end
    FROM billing.dashboard_subscriptions
    WHERE plan IN ('PROACT_PESSOAL','PROACT_SUITE') AND status = 'TRIALING'
    UNION ALL
    SELECT s.user_public_id, m.plan, s.current_period_end
    FROM billing.tb_subscriptions s JOIN modules m
      ON upper(coalesce(nullif(s.module_code,''),s.plan_code)) IN
         (m.legacy_code,'SUITE_COMPLETA','PRO_MENSAL','PRO_ANUAL','PROACT_ALL_IN_ONE')
    WHERE s.status = 'TRIALING'
)
SELECT DISTINCT p.account_id, m.plan
FROM periods p JOIN modules m ON m.plan = p.plan
WHERE (p.ends_at IS NULL OR p.ends_at <= now())
AND NOT EXISTS (
    SELECT 1 FROM periods live WHERE live.account_id = p.account_id
      AND live.plan = m.plan AND live.ends_at > now())
AND NOT EXISTS (
    SELECT 1 FROM billing.dashboard_subscriptions s
    WHERE m.plan = 'PROACT_PESSOAL' AND s.account_id = p.account_id
      AND s.plan IN ('PROACT_PESSOAL','PROACT_SUITE') AND s.status = 'ACTIVE' AND s.period_end > now())
AND NOT EXISTS (
    SELECT 1 FROM billing.tb_subscriptions s
    WHERE s.user_public_id = p.account_id AND s.status = 'ACTIVE'
      AND upper(coalesce(nullif(s.module_code,''),s.plan_code)) IN
          (m.legacy_code,'SUITE_COMPLETA','PRO_MENSAL','PRO_ANUAL','PROACT_ALL_IN_ONE'))
AND NOT EXISTS (
    SELECT 1 FROM auth.tb_users u JOIN auth.user_allowed_modules a ON a.user_id = u.id
    WHERE u.public_id = p.account_id AND (a.module_name = m.label
        OR (m.plan <> 'PROACT_PESSOAL' AND a.module_name LIKE m.label || ':%')
        OR (m.plan = 'PROACT_PESSOAL' AND a.module_name = 'Dashboards:Orçamento Mensal')));

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'pa_horas_backend') THEN
        GRANT SELECT ON registos.expired_module_trials TO pa_horas_backend;
    END IF;
END;
$$;
