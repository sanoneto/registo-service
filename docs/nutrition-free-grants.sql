BEGIN;
GRANT SELECT, INSERT, UPDATE (revoked_at, approved_at, accepted_at, notice) ON registos.nutrition_invite TO pa_horas_backend;
GRANT SELECT, INSERT, UPDATE (measured_micro, breach) ON registos.nutrition_pilot_usage TO pa_horas_backend;
GRANT SELECT ON registos.nutrition_invite, registos.nutrition_pilot_usage TO pa_backup_pg;
GRANT DELETE ON registos.nutrition_invite, registos.nutrition_pilot_usage TO pa_horas_backend;
GRANT SELECT, INSERT, DELETE ON registos.nutrition_consent_proof TO pa_horas_backend;
GRANT SELECT, INSERT, UPDATE, DELETE ON registos.nutrition_month_count, registos.nutrition_budget_tail TO pa_horas_backend;
GRANT SELECT, INSERT ON registos.nutrition_budget_stop TO pa_horas_backend;
GRANT SELECT ON registos.nutrition_consent_proof, registos.nutrition_month_count,
 registos.nutrition_budget_tail, registos.nutrition_budget_stop TO pa_backup_pg;
COMMIT;
