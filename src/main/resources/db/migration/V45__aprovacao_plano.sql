ALTER TABLE registos.planos
    ADD COLUMN cliente_id uuid,
    ADD COLUMN versao bigint NOT NULL DEFAULT 0,
    ADD COLUMN aprovado_por uuid,
    ADD COLUMN aprovado_em timestamptz,
    ADD CONSTRAINT planos_aprovacao_coerente CHECK (
        (aprovado_em IS NULL AND aprovado_por IS NULL)
        OR (aprovado_em IS NOT NULL AND aprovado_por IS NOT NULL AND cliente_id IS NOT NULL
            AND conta_associada IS TRUE AND especialista IS NOT NULL AND especialista = aprovado_por::text)
    );

-- Os planos existentes permanecem sem associação confirmada e sem aprovação.
CREATE INDEX planos_cliente_id_idx ON registos.planos(cliente_id);
