-- Decisions only. No company member is joined to a personal entitlement.
CREATE VIEW registos.personal_access AS
WITH modules(code,label,legacy) AS (VALUES
 ('GESTAO_HORAS','Gestão de Horas','GESTAO_HORAS'),
 ('AGENDA','Agenda','AGENDA'),
 ('PLANOS_TREINOS','Planos e Treinos','PLANOS_TREINOS'),
 ('PROACT_PESSOAL','Dashboards','DASHBOARDS_UTILIDADES')
)
SELECT t.account_id,m.code AS plan
FROM billing.dashboard_trials t JOIN modules m ON t.plan=m.code OR t.company_id IS NOT NULL
WHERE t.started_at<=now() AND t.expires_at>now()
UNION
SELECT d.account_id,m.code
FROM billing.dashboard_subscriptions d JOIN modules m ON d.plan=m.code OR d.plan='PROACT_SUITE'
WHERE d.status IN ('ACTIVE','TRIALING') AND d.period_end>now()
UNION
SELECT s.user_public_id,m.code
FROM billing.tb_subscriptions s JOIN modules m
 ON upper(coalesce(nullif(s.module_code,''),s.plan_code)) IN (m.legacy,'SUITE_COMPLETA','PRO_MENSAL','PRO_ANUAL','PROACT_ALL_IN_ONE')
WHERE s.status='ACTIVE' OR (s.status='TRIALING' AND s.current_period_end>now())
UNION
SELECT u.public_id,m.code
FROM auth.tb_users u JOIN auth.user_allowed_modules a ON a.user_id=u.id
JOIN modules m ON a.module_name=m.label OR (m.code<>'PROACT_PESSOAL' AND a.module_name LIKE m.label||':%')
 OR (m.code='PROACT_PESSOAL' AND a.module_name='Dashboards:Orçamento Mensal');
GRANT SELECT ON registos.personal_access TO pa_horas_backend;
