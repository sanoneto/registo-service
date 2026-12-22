CREATE VIEW registos.business_access AS
SELECT company_id AS empresa_id, plan = 'PROACT_SUITE' AS suite
FROM billing.dashboard_subscriptions
WHERE company_id IS NOT NULL AND plan IN ('PROACT_EMPRESAS','PROACT_SUITE')
  AND status IN ('ACTIVE','TRIALING') AND period_end > now()
UNION
SELECT company_id, true FROM billing.dashboard_trials
WHERE company_id IS NOT NULL AND started_at <= now() AND expires_at > now();

CREATE VIEW registos.commercial_expirations AS
WITH modules(plan, label, legacy_code) AS (VALUES
    ('GESTAO_HORAS', 'Gestão de Horas', 'GESTAO_HORAS'),
    ('PLANOS_TREINOS', 'Planos e Treinos', 'PLANOS_TREINOS'),
    ('AGENDA', 'Agenda', 'AGENDA'),
    ('PROACT_PESSOAL', 'Dashboards', 'DASHBOARDS_UTILIDADES')
), periods AS (
    SELECT t.account_id, m.plan, t.expires_at AS ends_at
    FROM billing.dashboard_trials t JOIN modules m ON t.plan=m.plan OR t.company_id IS NOT NULL
    UNION ALL
    SELECT s.account_id, m.plan, s.period_end
    FROM billing.dashboard_subscriptions s JOIN modules m
      ON s.plan='PROACT_SUITE' OR (s.plan='PROACT_PESSOAL' AND m.plan=s.plan)
    WHERE s.status IN ('ACTIVE','TRIALING')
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


CREATE TABLE registos.business_entry (
    id uuid PRIMARY KEY,
    empresa_id uuid NOT NULL REFERENCES registos.faturas_empresa(id),
    author_id uuid NOT NULL,
    kind varchar(12) NOT NULL CHECK (kind IN ('PROJECT','TEAM','EXPENSE','HOURS','EVENT','MEMBER')),
    title varchar(160) NOT NULL,
    entry_date date NOT NULL,
    quantity integer NOT NULL DEFAULT 0,
    parent_id uuid,
    member_id uuid,
    UNIQUE (empresa_id,id),
    FOREIGN KEY (empresa_id,parent_id) REFERENCES registos.business_entry(empresa_id,id),
    CHECK ((kind='HOURS' AND quantity BETWEEN 1 AND 1440 AND parent_id IS NOT NULL)
        OR (kind='EXPENSE' AND quantity > 0)
        OR (kind NOT IN ('EXPENSE','HOURS') AND quantity=0)),
    CHECK (kind <> 'MEMBER' OR (parent_id IS NOT NULL AND member_id IS NOT NULL))
);
CREATE INDEX business_by_company ON registos.business_entry(empresa_id,entry_date DESC);
CREATE UNIQUE INDEX business_team_member ON registos.business_entry(empresa_id,parent_id,member_id) WHERE kind='MEMBER';
GRANT SELECT ON registos.business_access,registos.commercial_expirations TO pa_horas_backend;
GRANT SELECT,INSERT ON registos.business_entry TO pa_horas_backend;
