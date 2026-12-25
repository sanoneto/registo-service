-- Apenas associações posteriores à criação. Não altera direitos históricos.
ALTER TABLE registos.planos ADD COLUMN associacao_diferida boolean NOT NULL DEFAULT false;

CREATE FUNCTION registos.defer_existing_association() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.conta_associada AND NEW.cliente_id IS NOT NULL AND NEW.cliente_id IS DISTINCT FROM OLD.cliente_id
       AND NEW.aprovado_em IS NULL AND NEW.estado_pedido IN ('PENDENTE','FECHADO') THEN
        NEW.associacao_diferida := true;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER training_defer_association BEFORE UPDATE OF cliente_id ON registos.planos
FOR EACH ROW EXECUTE FUNCTION registos.defer_existing_association();

-- A aprovação explícita mantém a reserva transacional V47.
CREATE OR REPLACE FUNCTION registos.bind_training_right() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    allowance integer;
    chosen record;
BEGIN
    IF NEW.cliente_id IS NULL OR NOT NEW.conta_associada THEN RETURN NEW; END IF;
    IF TG_OP='UPDATE' AND NEW.associacao_diferida THEN
        IF NEW.aprovado_em IS NULL THEN RETURN NEW; END IF;
        IF OLD.aprovado_em IS NOT NULL AND OLD.cliente_id=NEW.cliente_id THEN RETURN NEW; END IF;
        IF EXISTS (SELECT 1 FROM registos.training_right WHERE client_id=NEW.cliente_id AND plan_id=NEW.id) THEN
            IF NOT EXISTS (SELECT 1 FROM registos.training_effective_access
                WHERE plan_id=NEW.id AND access_state='ACTIVE' AND (valid_until IS NULL OR valid_until>now()))
            THEN RAISE EXCEPTION 'TRAINING_NO_RIGHT' USING ERRCODE='23514'; END IF;
            RETURN NEW;
        END IF;
    ELSIF TG_OP='UPDATE' AND OLD.conta_associada AND OLD.cliente_id=NEW.cliente_id THEN
        RETURN NEW;
    END IF;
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
DROP TRIGGER training_right_admission ON registos.planos;
CREATE TRIGGER training_right_admission AFTER INSERT OR UPDATE OF cliente_id,conta_associada,aprovado_em ON registos.planos
FOR EACH ROW EXECUTE FUNCTION registos.bind_training_right();
