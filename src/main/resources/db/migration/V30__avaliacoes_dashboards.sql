CREATE TABLE billing.dashboard_trials (
    scope_key text PRIMARY KEY,
    account_id uuid NOT NULL,
    company_id uuid REFERENCES registos.faturas_empresa(id),
    plan varchar(32) NOT NULL,
    granted_by uuid NOT NULL,
    started_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    expires_at timestamptz NOT NULL,
    CHECK (expires_at > started_at),
    CHECK (
        (plan = 'PROACT_PESSOAL' AND company_id IS NULL AND scope_key = 'account:' || account_id)
        OR (plan IN ('PLANOS_TREINOS', 'GESTAO_HORAS', 'AGENDA')
            AND company_id IS NULL AND scope_key = 'module:' || account_id || ':' || plan)
        OR (plan IN ('GESTAO_FATURAS', 'PROACT_EMPRESAS', 'PROACT_SUITE')
            AND company_id IS NOT NULL AND scope_key = 'company:' || company_id)
    )
);

CREATE INDEX dashboard_trials_suite_account
    ON billing.dashboard_trials (account_id) WHERE plan = 'PROACT_SUITE';

CREATE VIEW billing.dashboard_trial_accounts AS SELECT public_id FROM auth.tb_users;

CREATE VIEW registos.dashboard_trial_companies AS
SELECT id, denominacao FROM registos.faturas_empresa;

CREATE OR REPLACE VIEW registos.dashboard_billing_entitlements AS
SELECT company_id AS empresa_id
FROM billing.dashboard_subscriptions
WHERE company_id IS NOT NULL AND status IN ('ACTIVE', 'TRIALING') AND period_end > now()
UNION
SELECT company_id FROM billing.dashboard_trials WHERE company_id IS NOT NULL AND expires_at > now();

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'pa_horas_billing') THEN
        GRANT SELECT, INSERT ON billing.dashboard_trials TO pa_horas_billing;
        GRANT SELECT ON billing.dashboard_trial_accounts, registos.dashboard_trial_companies TO pa_horas_billing;
    END IF;
END;
$$;
