CREATE TABLE billing.dashboard_subscriptions (
    seq bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    id uuid NOT NULL UNIQUE,
    scope_key text NOT NULL,
    account_id uuid NOT NULL,
    company_id uuid REFERENCES registos.faturas_empresa(id),
    plan varchar(32) NOT NULL,
    price_id varchar(120) NOT NULL,
    checkout_id varchar(160) UNIQUE,
    stripe_subscription_id varchar(120) UNIQUE,
    status varchar(32) NOT NULL,
    period_end timestamptz,
    CONSTRAINT dashboard_subscription_scope CHECK (
        (plan = 'PROACT_PESSOAL' AND company_id IS NULL AND scope_key = 'account:' || account_id)
        OR (plan IN ('GESTAO_FATURAS', 'PROACT_EMPRESAS', 'PROACT_SUITE')
            AND company_id IS NOT NULL AND scope_key = 'company:' || company_id)
    )
);

CREATE INDEX dashboard_subscriptions_scope_order
    ON billing.dashboard_subscriptions (scope_key, seq DESC);
CREATE INDEX dashboard_subscriptions_company
    ON billing.dashboard_subscriptions (company_id) WHERE company_id IS NOT NULL;
CREATE INDEX dashboard_subscriptions_suite
    ON billing.dashboard_subscriptions (account_id, period_end) WHERE plan = 'PROACT_SUITE';

ALTER TABLE registos.faturas_empresa ADD COLUMN subscricao_exigida boolean NOT NULL DEFAULT false;
ALTER TABLE registos.faturas_empresa ALTER COLUMN subscricao_exigida SET DEFAULT true;

CREATE VIEW registos.dashboard_billing_members AS
SELECT empresa_id, user_public_id, (papel = 'PROPRIETARIO') AS proprietario
FROM registos.faturas_membro WHERE ativo;

CREATE VIEW registos.dashboard_billing_entitlements AS
SELECT DISTINCT company_id AS empresa_id
FROM billing.dashboard_subscriptions
WHERE company_id IS NOT NULL
  AND status IN ('ACTIVE', 'TRIALING') AND period_end > now();

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'pa_horas_billing') THEN
        GRANT USAGE ON SCHEMA registos TO pa_horas_billing;
        GRANT SELECT ON registos.dashboard_billing_members TO pa_horas_billing;
        GRANT SELECT, INSERT, UPDATE ON billing.dashboard_subscriptions TO pa_horas_billing;
        GRANT USAGE ON SEQUENCE billing.dashboard_subscriptions_seq_seq TO pa_horas_billing;
    END IF;
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'pa_horas_backend') THEN
        GRANT SELECT ON registos.dashboard_billing_entitlements TO pa_horas_backend;
    END IF;
END;
$$;
