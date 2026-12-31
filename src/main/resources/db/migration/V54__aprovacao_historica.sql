-- Conjunto fechado. data_create é LocalDate gerada pelo servidor.
-- O dia da instalação é ambíguo e fica excluído.
DO $$
BEGIN
 IF (SELECT count(*) FROM rc39.flyway_schema_history
     WHERE version='48' AND success AND checksum=-310046002) <> 1
 THEN RAISE EXCEPTION 'V48 ausente ou incompatível'; END IF;
END $$;

ALTER TABLE registos.planos ADD COLUMN anterior_v48 boolean NOT NULL DEFAULT false;
UPDATE registos.planos SET anterior_v48=true
WHERE data_create < (SELECT installed_on::date FROM rc39.flyway_schema_history
                     WHERE version='48' AND success AND checksum=-310046002);

-- Uma cópia, mesmo retrodatada, não herda a exceção. O primeiro vínculo
-- é permitido. A substituição do titular ou da identidade extingue a exceção.
CREATE FUNCTION registos.protect_pre48() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF TG_OP='INSERT' THEN
   NEW.anterior_v48 := false;
 ELSE
   NEW.anterior_v48 := OLD.anterior_v48
     AND OLD.id=NEW.id AND OLD.data_create IS NOT DISTINCT FROM NEW.data_create
     AND OLD.link IS NOT DISTINCT FROM NEW.link
     AND OLD.especialista IS NOT DISTINCT FROM NEW.especialista
     AND (OLD.cliente_id IS NULL OR OLD.cliente_id IS NOT DISTINCT FROM NEW.cliente_id);
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER training_protect_pre48 BEFORE INSERT OR UPDATE ON registos.planos
FOR EACH ROW EXECUTE FUNCTION registos.protect_pre48();

CREATE OR REPLACE FUNCTION registos.bind_training_right() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    allowance integer;
    chosen record;
BEGIN
    IF NEW.cliente_id IS NULL OR NOT NEW.conta_associada THEN RETURN NEW; END IF;
    -- Não alterar vínculos comerciais existentes, mesmo expirados.
    IF TG_OP='UPDATE' AND NEW.anterior_v48 AND NEW.retirado_em IS NULL
       AND NOT EXISTS (SELECT FROM registos.training_right WHERE plan_id=NEW.id)
       AND NOT EXISTS (SELECT FROM registos.training_effective_access WHERE plan_id=NEW.id)
    THEN RETURN NEW; END IF;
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
