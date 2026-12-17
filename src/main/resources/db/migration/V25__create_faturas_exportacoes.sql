ALTER TABLE registos.faturas_fatura ADD COLUMN categoria varchar(80)
    CHECK (categoria IS NULL OR btrim(categoria) <> '');
CREATE INDEX ix_faturas_consulta_empresa_data
    ON registos.faturas_fatura (empresa_id, data_emissao, id);

ALTER TABLE registos.faturas_auditoria DROP CONSTRAINT faturas_auditoria_acao_check;
ALTER TABLE registos.faturas_auditoria ADD CONSTRAINT faturas_auditoria_acao_check
    CHECK (acao IN ('IMPORTADA','ARQUIVO_INCOMPLETO','EM_REVISAO','CONFIRMADA','DOWNLOAD_AUTORIZADO','CATEGORIA_ALTERADA'));

CREATE TABLE registos.faturas_exportacao (
    id uuid PRIMARY KEY,
    empresa_id uuid NOT NULL REFERENCES registos.faturas_empresa(id),
    autor uuid NOT NULL,
    empresa_nome varchar(200) NOT NULL,
    empresa_nif varchar(9) NOT NULL,
    formato varchar(4) NOT NULL CHECK (formato IN ('XLSX','CSV','PDF','ZIP')),
    estado varchar(16) NOT NULL CHECK (estado IN ('PENDENTE','A_PROCESSAR','DISPONIVEL','FALHOU')),
    filtro jsonb NOT NULL,
    csv jsonb NOT NULL,
    quantidade integer NOT NULL CHECK (quantidade > 0),
    criada_em timestamptz NOT NULL,
    gerada_em timestamptz,
    expira_em timestamptz,
    reserva_ate timestamptz,
    reserva uuid,
    tentativas integer NOT NULL CHECK (tentativas BETWEEN 0 AND 2),
    chave varchar(150) UNIQUE CHECK (chave IS NULL OR chave LIKE 'relatorios/%'),
    erro varchar(48),
    UNIQUE (empresa_id,id),
    FOREIGN KEY (empresa_id, autor) REFERENCES registos.faturas_membro(empresa_id, user_public_id),
    CHECK ((estado = 'A_PROCESSAR') = (reserva IS NOT NULL AND reserva_ate IS NOT NULL)),
    CHECK ((estado = 'DISPONIVEL') = (chave IS NOT NULL AND gerada_em IS NOT NULL AND expira_em IS NOT NULL))
);
CREATE INDEX ix_faturas_exportacao_empresa_data ON registos.faturas_exportacao (empresa_id, criada_em DESC, id DESC);
CREATE INDEX ix_faturas_exportacao_fila ON registos.faturas_exportacao (criada_em, id)
    WHERE estado IN ('PENDENTE','A_PROCESSAR');

CREATE TABLE registos.faturas_exportacao_item (
    id uuid PRIMARY KEY,
    empresa_id uuid NOT NULL,
    exportacao_id uuid NOT NULL,
    fatura_id uuid NOT NULL,
    ordem int NOT NULL CHECK (ordem >= 0),
    snapshot jsonb NOT NULL,
    UNIQUE (empresa_id, exportacao_id, ordem),
    UNIQUE (empresa_id, exportacao_id, fatura_id),
    FOREIGN KEY (empresa_id,exportacao_id) REFERENCES registos.faturas_exportacao(empresa_id,id),
    FOREIGN KEY (empresa_id,fatura_id) REFERENCES registos.faturas_fatura(empresa_id,id)
);
