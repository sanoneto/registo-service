-- Uma linha por conta serializa admissões, incluindo a primeira. NULL preserva direitos sem teto contratado.
CREATE TABLE registos.training_plan_limits (
    cliente_id uuid PRIMARY KEY,
    max_active integer CHECK (max_active >= 0),
    max_monthly integer CHECK (max_monthly >= 0),
    revision bigint NOT NULL DEFAULT 0
);
CREATE TABLE registos.training_plan_admissions (
    cliente_id uuid NOT NULL,
    plano_id uuid NOT NULL,
    admitted_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (cliente_id, plano_id)
);
CREATE INDEX training_admissions_month ON registos.training_plan_admissions (cliente_id, admitted_at);
CREATE INDEX training_pending_account ON registos.planos (cliente_id, estado_pedido)
    WHERE estado_plano='ATIVO' AND conta_associada;

CREATE FUNCTION registos.control_training_admission() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    limits registos.training_plan_limits%ROWTYPE;
    pending boolean;
    same_client boolean := false;
    month_start timestamptz := date_trunc('month',CURRENT_TIMESTAMP AT TIME ZONE 'Europe/Lisbon') AT TIME ZONE 'Europe/Lisbon';
BEGIN
    IF NEW.cliente_id IS NULL OR NOT NEW.conta_associada OR NEW.estado_plano <> 'ATIVO'
        OR NEW.estado_pedido NOT IN ('PENDENTE','A_PROCESSAR','FINALIZADO') THEN RETURN NEW; END IF;
    pending := NEW.aprovado_em IS NULL OR NEW.estado_pedido <> 'FINALIZADO';
    IF TG_OP='UPDATE' THEN
        same_client := OLD.cliente_id IS NOT DISTINCT FROM NEW.cliente_id AND OLD.conta_associada;
        -- Alterações dentro da mesma fase preservam os pedidos históricos, mesmo duplicados.
        IF same_client AND OLD.estado_plano='ATIVO' AND OLD.estado_pedido IN ('PENDENTE','A_PROCESSAR','FINALIZADO')
           AND pending = (OLD.aprovado_em IS NULL OR OLD.estado_pedido <> 'FINALIZADO')
           AND (pending OR (OLD.data_fim IS NULL OR OLD.data_fim>=CURRENT_DATE)) THEN RETURN NEW; END IF;
    END IF;
    INSERT INTO registos.training_plan_limits AS l(cliente_id) VALUES(NEW.cliente_id)
        ON CONFLICT(cliente_id) DO UPDATE SET revision=l.revision+1 RETURNING * INTO limits;
    IF pending AND EXISTS (
        SELECT 1 FROM registos.planos p WHERE p.cliente_id=NEW.cliente_id AND p.id<>NEW.id
        AND p.conta_associada AND p.estado_plano='ATIVO'
        AND (p.estado_pedido IN ('PENDENTE','A_PROCESSAR') OR (p.estado_pedido='FINALIZADO' AND p.aprovado_em IS NULL))
    ) THEN RAISE EXCEPTION 'TRAINING_PENDING' USING ERRCODE='23514'; END IF;
    IF limits.max_active IS NOT NULL AND limits.max_active <= (
        SELECT count(*) FROM registos.planos p WHERE p.cliente_id=NEW.cliente_id AND p.id<>NEW.id
        AND p.conta_associada AND p.estado_plano='ATIVO' AND p.estado_pedido='FINALIZADO'
        AND p.aprovado_em IS NOT NULL AND (p.data_fim IS NULL OR p.data_fim>=CURRENT_DATE)
    ) THEN RAISE EXCEPTION 'TRAINING_ACTIVE_LIMIT' USING ERRCODE='23514'; END IF;
    IF NOT same_client THEN
        INSERT INTO registos.training_plan_admissions(cliente_id,plano_id) VALUES(NEW.cliente_id,NEW.id)
        ON CONFLICT DO NOTHING;
        IF FOUND AND limits.max_monthly IS NOT NULL AND limits.max_monthly < (
            SELECT count(*) FROM registos.training_plan_admissions
            WHERE cliente_id=NEW.cliente_id AND admitted_at>=month_start
        ) THEN RAISE EXCEPTION 'TRAINING_MONTHLY_LIMIT' USING ERRCODE='23514'; END IF;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER training_admission BEFORE INSERT OR UPDATE OF cliente_id,conta_associada,estado_plano,estado_pedido,aprovado_em,data_fim
ON registos.planos FOR EACH ROW EXECUTE FUNCTION registos.control_training_admission();
