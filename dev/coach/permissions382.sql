-- Provision after V56 under the controlled migration owner, without role inheritance for the runtime.
BEGIN;
SET LOCAL search_path=pg_catalog,pg_temp;
-- Provision pa_coach_lookup separately as a dedicated NOLOGIN role with no memberships.
DO $guard$
BEGIN
 IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname='pa_coach_lookup' AND NOT rolcanlogin AND NOT rolsuper
     AND NOT rolcreatedb AND NOT rolcreaterole AND NOT rolbypassrls AND NOT rolreplication)
 OR EXISTS (SELECT FROM pg_auth_members WHERE member='pa_coach_lookup'::regrole)
 OR pg_has_role('pa_horas_backend','pa_coach_lookup','MEMBER') THEN
   RAISE EXCEPTION 'Unsafe lookup role';
 END IF;
END $guard$;
GRANT USAGE ON SCHEMA registos, billing, coach_local TO pa_coach_lookup;
GRANT SELECT (cliente_id, id, retirado_em, conta_associada, estado_plano, estado_pedido, aprovado_em,
    aprovado_por, especialista, data_inicio, data_fim) ON registos.planos TO pa_coach_lookup;
GRANT SELECT (plan_id, client_id, source, acquisition) ON registos.training_right TO pa_coach_lookup;
GRANT SELECT (client_id, source, acquisition, expires, bound_plan) ON registos.training_acquisition TO pa_coach_lookup;
GRANT SELECT (plan_id, source, access_state, valid_until) ON registos.training_effective_access TO pa_coach_lookup;
GRANT SELECT (user_public_id, stripe_subscription_id, id, plan_code, status, current_period_end)
    ON billing.tb_subscriptions TO pa_coach_lookup;
GRANT SELECT (account_key, verified_until) ON coach_local.adult TO pa_coach_lookup;
CREATE OR REPLACE FUNCTION coach_local.eligible_plans(subject_id uuid, product_code text)
RETURNS SETOF uuid LANGUAGE plpgsql SECURITY DEFINER
SET search_path=pg_catalog,pg_temp SET plan_cache_mode=force_generic_plan AS $fn$
BEGIN
    IF subject_id IS NULL OR product_code IS NULL OR product_code !~ '^[A-Za-z0-9_-]{1,80}$' THEN RETURN; END IF;
    -- Correlate each aggregate with one acquisition/plan before evaluating the access views.
    RETURN QUERY
        SELECT DISTINCT p.id
        FROM registos.planos p
        JOIN registos.training_right r ON r.plan_id=p.id AND r.client_id=p.cliente_id
        JOIN LATERAL (SELECT client_id,bound_plan,expires FROM registos.training_acquisition
                      WHERE acquisition=r.acquisition AND source='SUBSCRIPTION' OFFSET 0) a ON a.client_id=r.client_id AND (a.bound_plan IS NULL OR a.bound_plan=p.id)
        JOIN LATERAL (SELECT source,access_state,valid_until FROM registos.training_effective_access
                      WHERE plan_id=p.id OFFSET 0) e ON e.source=r.source
        JOIN billing.tb_subscriptions s ON s.user_public_id=r.client_id
             AND coalesce(nullif(s.stripe_subscription_id,''),'local-'||s.id)=r.acquisition
        WHERE p.cliente_id=subject_id AND r.source='SUBSCRIPTION'
          AND s.plan_code=product_code AND s.status='ACTIVE' AND s.current_period_end>clock_timestamp()
          AND a.expires>clock_timestamp() AND e.access_state='ACTIVE'
          AND (e.valid_until IS NULL OR e.valid_until>clock_timestamp())
          AND p.retirado_em IS NULL AND p.conta_associada AND p.estado_plano='ATIVO'
          AND p.estado_pedido='FINALIZADO' AND p.aprovado_em<=clock_timestamp()
          AND p.aprovado_por<>p.cliente_id AND p.especialista=p.aprovado_por::text
          AND p.data_inicio<=(clock_timestamp() AT TIME ZONE 'Europe/Lisbon')::date
          AND (p.data_fim IS NULL OR p.data_fim>=(clock_timestamp() AT TIME ZONE 'Europe/Lisbon')::date)
          AND EXISTS (SELECT 1 FROM coach_local.adult proof
                       WHERE proof.account_key=encode(sha256(convert_to('COACH_LOCAL/'||subject_id::text,'UTF8')),'hex')
                       AND proof.verified_until>clock_timestamp());
END
$fn$;
REVOKE ALL ON FUNCTION coach_local.eligible_plans(uuid,text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION coach_local.eligible_plans(uuid,text) TO pa_horas_backend;
GRANT CREATE ON SCHEMA coach_local TO pa_coach_lookup;
ALTER FUNCTION coach_local.eligible_plans(uuid,text) OWNER TO pa_coach_lookup;
REVOKE CREATE ON SCHEMA coach_local FROM pa_coach_lookup;
COMMIT;
