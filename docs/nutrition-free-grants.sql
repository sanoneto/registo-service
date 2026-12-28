BEGIN;
GRANT SELECT, INSERT, UPDATE (revoked_at, approved_at, accepted_at, notice) ON registos.nutrition_invite TO pa_horas_backend;
GRANT SELECT, INSERT, UPDATE (measured_micro, breach) ON registos.nutrition_pilot_usage TO pa_horas_backend;
GRANT SELECT ON registos.nutrition_invite, registos.nutrition_pilot_usage TO pa_backup_pg;
COMMIT;
