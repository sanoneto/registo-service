-- O histórico V45/V46 permanece intacto. A subscrição é a aquisição, não cada webhook ou renovação.
ALTER TABLE registos.training_plan_limits
    ADD COLUMN regenerations integer NOT NULL DEFAULT 2 CHECK (regenerations BETWEEN 0 AND 100);

CREATE TABLE registos.training_right (
    source text NOT NULL,
    acquisition text NOT NULL,
    client_id uuid NOT NULL,
    plan_id uuid NOT NULL,
    generation_limit integer NOT NULL CHECK (generation_limit BETWEEN 1 AND 101),
    used integer NOT NULL DEFAULT 0 CHECK (used BETWEEN 0 AND generation_limit),
    PRIMARY KEY (source,acquisition),
    UNIQUE (client_id,plan_id)
);
CREATE TABLE registos.training_command (
    actor uuid NOT NULL,
    command_id uuid NOT NULL,
    client_id uuid NOT NULL,
    fingerprint text NOT NULL,
    plan_id uuid,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (actor,command_id)
);
CREATE TABLE registos.training_previous_version (
    client_id uuid NOT NULL, plan_id uuid NOT NULL, command_id uuid NOT NULL,
    actor uuid NOT NULL, captured_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    plan_record jsonb NOT NULL, content jsonb NOT NULL,
    PRIMARY KEY (actor,command_id)
);

-- Não expor identificadores Stripe nas respostas HTTP. Excluir pagamentos de renovações e reembolsos.
CREATE VIEW registos.training_acquisition AS
WITH sources AS (
 SELECT s.user_public_id client_id,'SUBSCRIPTION'::text source,
        coalesce(nullif(s.stripe_subscription_id,''),'local-'||s.id) acquisition,
        s.current_period_end expires, g.plan_id, g.request_id
 FROM billing.tb_subscriptions s
 LEFT JOIN billing.training_grant g ON g.subscription_id=s.id AND g.source='SUBSCRIPTION'
 WHERE s.status='ACTIVE' AND (s.current_period_end IS NULL OR s.current_period_end>now())
   AND coalesce(nullif(s.module_code,''),s.plan_code) IN ('PLANOS_TREINOS','SUITE_COMPLETA','PRO_MENSAL','PRO_ANUAL','PROACT_ALL_IN_ONE')
 UNION ALL
 SELECT p.user_public_id,'PURCHASE',p.stripe_payment_intent_id,g.expires_at,g.plan_id,g.request_id
 FROM billing.tb_payment_history p
 LEFT JOIN billing.training_grant g ON g.payment_id=p.id AND g.source='PURCHASE'
 WHERE p.status='PAID' AND p.amount>0 AND p.subscription_id IS NULL AND nullif(p.stripe_payment_intent_id,'') IS NOT NULL
   AND coalesce(nullif(p.module_code,''),p.plan_code) IN ('PLANOS_TREINOS','SUITE_COMPLETA','PRO_MENSAL','PRO_ANUAL','PROACT_ALL_IN_ONE')
   AND NOT EXISTS (SELECT 1 FROM billing.training_refund r WHERE r.payment_intent=p.stripe_payment_intent_id AND r.fully_refunded)
 UNION ALL
 SELECT t.public_id,'MANUAL',g.request_id::text,g.expires_at,g.plan_id,g.request_id
 FROM billing.training_grant g JOIN registos.training_billing_subject t ON t.id=g.plan_id
 WHERE g.source='MANUAL'
)
SELECT min(client_id::text)::uuid client_id,source,acquisition,min(expires) expires,min(plan_id::text)::uuid bound_plan
FROM sources GROUP BY source,acquisition
HAVING count(DISTINCT client_id)=1 AND count(DISTINCT plan_id)<=1
   AND (min(expires) IS NULL OR min(expires)>now());

-- Bloqueio por conta partilhado com a regra de admissão V46.
CREATE FUNCTION registos.bind_training_right() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    allowance integer;
    chosen record;
BEGIN
    IF NEW.cliente_id IS NULL OR NOT NEW.conta_associada THEN RETURN NEW; END IF;
    IF TG_OP='UPDATE' AND OLD.conta_associada AND OLD.cliente_id=NEW.cliente_id THEN RETURN NEW; END IF;
    INSERT INTO registos.training_plan_limits AS l(cliente_id) VALUES(NEW.cliente_id)
        ON CONFLICT(cliente_id) DO UPDATE SET revision=l.revision+1 RETURNING 1+regenerations INTO allowance;
    IF EXISTS (SELECT 1 FROM registos.training_right WHERE client_id=NEW.cliente_id AND plan_id=NEW.id) THEN RETURN NEW; END IF;
    SELECT a.* INTO chosen FROM registos.training_acquisition a
    WHERE a.client_id=NEW.cliente_id AND (a.bound_plan IS NULL OR a.bound_plan=NEW.id)
      AND NOT EXISTS (SELECT 1 FROM registos.training_right r WHERE r.source=a.source AND r.acquisition=a.acquisition)
    ORDER BY a.bound_plan NULLS LAST,a.expires NULLS LAST,a.source,a.acquisition LIMIT 1;
    IF NOT FOUND THEN RAISE EXCEPTION 'TRAINING_NO_RIGHT' USING ERRCODE='23514'; END IF;
    INSERT INTO registos.training_right(source,acquisition,client_id,plan_id,generation_limit)
    VALUES(chosen.source,chosen.acquisition,NEW.cliente_id,NEW.id,allowance);
    RETURN NEW;
END $$;
CREATE TRIGGER training_right_admission AFTER INSERT OR UPDATE OF cliente_id,conta_associada ON registos.planos
FOR EACH ROW EXECUTE FUNCTION registos.bind_training_right();

-- Só reconhecer ligações comerciais históricas explícitas, sem inferir pelo nome ou pela data.
INSERT INTO registos.training_right(source,acquisition,client_id,plan_id,generation_limit)
SELECT DISTINCT ON (a.client_id,a.bound_plan) a.source,a.acquisition,a.client_id,a.bound_plan,3
FROM registos.training_acquisition a JOIN registos.planos p ON p.id=a.bound_plan AND p.cliente_id=a.client_id
WHERE p.conta_associada ORDER BY a.client_id,a.bound_plan,a.expires DESC NULLS FIRST,a.acquisition;

CREATE VIEW registos.training_effective_access AS
SELECT a.plan_id,a.source,a.payment,a.access_state,a.valid_until,a.renew_at FROM billing.training_access a
UNION ALL
SELECT r.plan_id,r.source,'PAID',CASE WHEN a.client_id IS NULL THEN 'EXPIRED' ELSE 'ACTIVE' END,
       a.expires,NULL::timestamptz
FROM registos.training_right r JOIN registos.planos p ON p.id=r.plan_id AND p.cliente_id=r.client_id
LEFT JOIN registos.training_acquisition a ON a.source=r.source AND a.acquisition=r.acquisition
    AND a.client_id=r.client_id AND (a.bound_plan IS NULL OR a.bound_plan=p.id)
WHERE NOT EXISTS (SELECT 1 FROM billing.training_access b WHERE b.plan_id=r.plan_id);
