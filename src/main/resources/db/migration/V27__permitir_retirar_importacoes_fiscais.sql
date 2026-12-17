ALTER TABLE registos.faturas_importacao
    DROP CONSTRAINT faturas_importacao_estado_check,
    ADD CONSTRAINT faturas_importacao_estado_check
        CHECK (estado IN ('PENDENTE_ARQUIVO','ARQUIVO_INCOMPLETO','EM_REVISAO','CONFIRMADA','ELIMINADA'));

ALTER TABLE registos.faturas_documento
    ADD COLUMN retirado_em timestamptz,
    ADD COLUMN limpar_apos timestamptz,
    ADD CONSTRAINT ck_faturas_documento_retirado CHECK (
        (retirado_em IS NULL OR NOT definitivo) AND (limpar_apos IS NULL OR retirado_em IS NOT NULL)
    ),
    DROP CONSTRAINT faturas_documento_empresa_id_importacao_id_ordem_key;

CREATE UNIQUE INDEX uq_faturas_documento_ordem_atual
    ON registos.faturas_documento(empresa_id, importacao_id, ordem) WHERE retirado_em IS NULL;
CREATE INDEX ix_faturas_documento_limpeza
    ON registos.faturas_documento(limpar_apos, id) WHERE limpar_apos IS NOT NULL;

ALTER TABLE registos.faturas_auditoria
    DROP CONSTRAINT faturas_auditoria_acao_check,
    ADD CONSTRAINT faturas_auditoria_acao_check CHECK (acao IN (
        'IMPORTADA','ARQUIVO_INCOMPLETO','EM_REVISAO','CONFIRMADA','DOWNLOAD_AUTORIZADO',
        'CATEGORIA_ALTERADA','ELIMINADA','DOCUMENTO_SUBSTITUIDO'
    ));
