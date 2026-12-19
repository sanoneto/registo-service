CREATE TABLE registos.faturas_importacao (
    id uuid PRIMARY KEY,
    empresa_id uuid NOT NULL REFERENCES registos.faturas_empresa(id),
    autor uuid NOT NULL,
    criada_em timestamptz NOT NULL,
    estado varchar(24) NOT NULL CHECK (estado IN ('PENDENTE_ARQUIVO','ARQUIVO_INCOMPLETO','EM_REVISAO','CONFIRMADA')),
    fatura_id uuid,
    extracao jsonb NOT NULL,
    UNIQUE (empresa_id, id),
    FOREIGN KEY (empresa_id, autor) REFERENCES registos.faturas_membro(empresa_id, user_public_id),
    CHECK ((estado = 'CONFIRMADA') = (fatura_id IS NOT NULL))
);
CREATE INDEX ix_faturas_importacao_empresa_data ON registos.faturas_importacao(empresa_id, criada_em DESC, id DESC);

CREATE TABLE registos.faturas_fatura (
    id uuid PRIMARY KEY,
    empresa_id uuid NOT NULL,
    importacao_id uuid NOT NULL,
    autor uuid NOT NULL,
    confirmada_em timestamptz NOT NULL,
    pais_emitente varchar(2) NOT NULL,
    nif_emitente varchar(32) NOT NULL,
    nome_emitente varchar(200),
    nif_adquirente varchar(32),
    tipo varchar(2) NOT NULL CHECK (tipo IN ('FT','FS','FR','NC','ND')),
    numero varchar(120) NOT NULL,
    numero_normalizado varchar(120) NOT NULL,
    atcud varchar(70),
    data_emissao date NOT NULL,
    moeda varchar(3) NOT NULL,
    total numeric(19,4) NOT NULL,
    iva numeric(19,4) NOT NULL,
    confirmacao_sha256 varchar(64) NOT NULL CHECK (confirmacao_sha256 ~ '^[0-9a-f]{64}$'),
    UNIQUE (empresa_id, id),
    UNIQUE (empresa_id, importacao_id),
    UNIQUE (empresa_id, importacao_id, id),
    CONSTRAINT uq_faturas_identidade UNIQUE (empresa_id, pais_emitente, nif_emitente, tipo, numero_normalizado),
    FOREIGN KEY (empresa_id, importacao_id) REFERENCES registos.faturas_importacao(empresa_id, id),
    FOREIGN KEY (empresa_id, autor) REFERENCES registos.faturas_membro(empresa_id, user_public_id)
);
CREATE UNIQUE INDEX uq_faturas_atcud ON registos.faturas_fatura(empresa_id,pais_emitente,nif_emitente,atcud)
    WHERE atcud IS NOT NULL;

ALTER TABLE registos.faturas_importacao ADD CONSTRAINT fk_faturas_importacao_resultado
    FOREIGN KEY (empresa_id, id, fatura_id) REFERENCES registos.faturas_fatura(empresa_id, importacao_id, id);

CREATE TABLE registos.faturas_documento (
    id uuid PRIMARY KEY,
    empresa_id uuid NOT NULL,
    importacao_id uuid NOT NULL,
    ordem int NOT NULL CHECK (ordem >= 0),
    tipo varchar(32) NOT NULL CHECK (tipo IN ('application/pdf','image/jpeg','image/png')),
    paginas int NOT NULL CHECK (paginas > 0),
    tamanho int NOT NULL CHECK (tamanho > 0),
    sha256 varchar(64) NOT NULL CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    chave varchar(80) NOT NULL UNIQUE,
    arquivado boolean NOT NULL,
    definitivo boolean NOT NULL CHECK (NOT definitivo OR arquivado),
    UNIQUE (empresa_id, importacao_id, ordem),
    UNIQUE (empresa_id, importacao_id, id),
    FOREIGN KEY (empresa_id, importacao_id) REFERENCES registos.faturas_importacao(empresa_id, id)
);
CREATE UNIQUE INDEX uq_faturas_documento_sha256 ON registos.faturas_documento(empresa_id, sha256) WHERE definitivo;

CREATE TABLE registos.faturas_iva (
    id uuid PRIMARY KEY,
    empresa_id uuid NOT NULL,
    fatura_id uuid NOT NULL,
    regiao varchar(12),
    regime varchar(24) NOT NULL,
    taxa numeric(7,4),
    base numeric(19,4) NOT NULL,
    imposto numeric(19,4) NOT NULL,
    FOREIGN KEY (empresa_id, fatura_id) REFERENCES registos.faturas_fatura(empresa_id, id)
);
CREATE INDEX ix_faturas_iva_fatura ON registos.faturas_iva(empresa_id, fatura_id);

CREATE TABLE registos.faturas_auditoria (
    id uuid PRIMARY KEY,
    empresa_id uuid NOT NULL,
    importacao_id uuid NOT NULL,
    documento_id uuid,
    autor uuid NOT NULL,
    ocorrida_em timestamptz NOT NULL,
    acao varchar(32) NOT NULL CHECK (acao IN ('IMPORTADA','ARQUIVO_INCOMPLETO','EM_REVISAO','CONFIRMADA','DOWNLOAD_AUTORIZADO')),
    FOREIGN KEY (empresa_id, importacao_id) REFERENCES registos.faturas_importacao(empresa_id, id),
    FOREIGN KEY (empresa_id, importacao_id, documento_id) REFERENCES registos.faturas_documento(empresa_id, importacao_id, id),
    FOREIGN KEY (empresa_id, autor) REFERENCES registos.faturas_membro(empresa_id, user_public_id)
);
CREATE INDEX ix_faturas_auditoria_importacao ON registos.faturas_auditoria(empresa_id, importacao_id, ocorrida_em);
