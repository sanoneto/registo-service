-- Manual provisioning by the owner on an isolated DEV database after V56.
-- No enrolment, proof or decision is created by this script.
BEGIN;
CREATE TABLE coach_local.dev_pilot (
    singleton boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    account_key char(64) NOT NULL,
    proof_id uuid NOT NULL,
    started_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    revoked_at timestamptz
);
REVOKE ALL ON coach_local.dev_pilot FROM PUBLIC, pa_horas_backend;

CREATE VIEW coach_local.dev_pilot_plans WITH (security_barrier=true) AS
SELECT p.id AS plan_id, p.cliente_id AS client_id
FROM coach_local.dev_pilot d
JOIN coach_local.adult a ON a.account_key=d.account_key AND a.proof_id=d.proof_id
JOIN registos.planos p ON d.account_key=encode(sha256(convert_to('COACH_LOCAL/'||p.cliente_id::text,'UTF8')),'hex')
WHERE d.revoked_at IS NULL AND d.started_at<=statement_timestamp()
  AND statement_timestamp()<d.started_at + interval '720 hours'
  AND a.verified_until>statement_timestamp()
  AND NOT EXISTS (SELECT FROM coach_local.privacy_event v WHERE v.account_key=d.account_key
                  AND v.proof_id=d.proof_id AND v.recorded_at<d.started_at)
  AND p.retirado_em IS NULL AND p.conta_associada AND p.estado_plano='ATIVO'
  AND p.estado_pedido='FINALIZADO' AND p.aprovado_em<=statement_timestamp()
  AND p.aprovado_por<>p.cliente_id AND p.especialista=p.aprovado_por::text
  AND p.data_inicio<=(statement_timestamp() AT TIME ZONE 'Europe/Lisbon')::date
  AND (p.data_fim IS NULL OR p.data_fim>=(statement_timestamp() AT TIME ZONE 'Europe/Lisbon')::date)
  AND NOT EXISTS (SELECT FROM registos.training_effective_access e WHERE e.plan_id=p.id
                  AND (e.access_state IS DISTINCT FROM 'ACTIVE' OR e.valid_until<=statement_timestamp()));
REVOKE ALL ON coach_local.dev_pilot_plans FROM PUBLIC;
GRANT SELECT ON coach_local.dev_pilot_plans TO pa_horas_backend;
COMMIT;
