BEGIN;
DO $$
BEGIN
    IF current_database() NOT IN ('trialcurrent','proact_v1_dev') OR
        (SELECT count(*) FROM registos.flyway_schema_history
          WHERE success AND (version,checksum) IN (('29',-49735860),('30',-804869884),('36',2096510569))) <> 3 THEN
        RAISE EXCEPTION 'Destino DEV ou histórico inesperado';
    END IF;
END $$;
GRANT SELECT ON registos.dashboard_billing_members, registos.dashboard_trial_companies,
    billing.dashboard_trial_accounts TO proact_v1_billing;
GRANT SELECT, INSERT ON billing.dashboard_trials TO proact_v1_billing;
GRANT SELECT, INSERT, UPDATE ON billing.dashboard_subscriptions TO proact_v1_billing;
GRANT USAGE ON SEQUENCE billing.dashboard_subscriptions_seq_seq TO proact_v1_billing;
GRANT SELECT ON registos.dashboard_billing_entitlements, registos.expired_module_trials TO proact_registo_runtime;
GRANT SELECT (subscricao_exigida) ON registos.faturas_empresa TO proact_registo_runtime;
COMMIT;
SELECT has_table_privilege('proact_v1_billing','billing.dashboard_trials','SELECT'),
       has_table_privilege('proact_v1_billing','billing.dashboard_trials','INSERT'),
       has_table_privilege('proact_registo_runtime','registos.expired_module_trials','SELECT'),
       has_table_privilege('proact_registo_runtime','registos.dashboard_billing_entitlements','SELECT');