CREATE TABLE registos.faturas_envio_config (
    empresa_id uuid PRIMARY KEY REFERENCES registos.faturas_empresa(id),
    autor uuid NOT NULL,
    periodicidade varchar(12) NOT NULL CHECK (periodicidade IN ('MANUAL','MENSAL','TRIMESTRAL','ANUAL')),
    dia integer NOT NULL CHECK (dia BETWEEN 1 AND 31),
    formatos jsonb NOT NULL,
    aprovacao_manual boolean NOT NULL,
    automatico boolean NOT NULL DEFAULT false,
    FOREIGN KEY (empresa_id, autor) REFERENCES registos.faturas_membro(empresa_id,user_public_id)
);

CREATE TABLE registos.faturas_envio_destinatario (
    id uuid PRIMARY KEY,
    empresa_id uuid NOT NULL REFERENCES registos.faturas_empresa(id),
    nome varchar(120) NOT NULL,
    email varchar(254) NOT NULL,
    principal boolean NOT NULL,
    ativo boolean NOT NULL,
    verificado_em timestamptz,
    verificacao_id uuid,
    UNIQUE (empresa_id,id),
    UNIQUE (empresa_id,email)
);
CREATE UNIQUE INDEX ux_faturas_destinatario_principal ON registos.faturas_envio_destinatario(empresa_id) WHERE ativo AND principal;

CREATE TABLE registos.faturas_envio (
    id uuid PRIMARY KEY,
    empresa_id uuid NOT NULL REFERENCES registos.faturas_empresa(id),
    autor uuid NOT NULL,
    reenvio_de uuid,
    inicio date NOT NULL,
    fim date NOT NULL CHECK (fim >= inicio),
    criado_em timestamptz NOT NULL,
    aprovado_em timestamptz,
    chave_automatica varchar(32),
    tipo varchar(16) NOT NULL CHECK (tipo IN ('MANUAL','AUTOMATICO','COMPLEMENTAR','REENVIO')),
    estado varchar(24) NOT NULL CHECK (estado IN ('AGUARDA_APROVACAO','PREPARACAO','EM_ENVIO','FALHA_PREPARACAO','REVOGADO')),
    relatorios jsonb NOT NULL,
    totais jsonb NOT NULL,
    quantidade_originais integer NOT NULL CHECK (quantidade_originais >= 0),
    UNIQUE (empresa_id,id),
    UNIQUE (empresa_id,chave_automatica),
    FOREIGN KEY (empresa_id,autor) REFERENCES registos.faturas_membro(empresa_id,user_public_id),
    FOREIGN KEY (empresa_id,reenvio_de) REFERENCES registos.faturas_envio(empresa_id,id)
);
CREATE INDEX ix_faturas_envio_historico ON registos.faturas_envio(empresa_id,criado_em DESC);
CREATE INDEX ix_faturas_envio_preparacao ON registos.faturas_envio(criado_em,id) WHERE estado='PREPARACAO';

CREATE TABLE registos.faturas_envio_item (
    id uuid PRIMARY KEY,
    empresa_id uuid NOT NULL,
    envio_id uuid NOT NULL,
    fatura_id uuid NOT NULL,
    revisao varchar(64) NOT NULL,
    apos_fecho boolean NOT NULL,
    UNIQUE (empresa_id,envio_id,fatura_id),
    FOREIGN KEY (empresa_id,envio_id) REFERENCES registos.faturas_envio(empresa_id,id),
    FOREIGN KEY (empresa_id,fatura_id) REFERENCES registos.faturas_fatura(empresa_id,id)
);
CREATE INDEX ix_faturas_envio_item_fatura ON registos.faturas_envio_item(empresa_id,fatura_id);

CREATE TABLE registos.faturas_envio_convite (
    id uuid PRIMARY KEY,
    empresa_id uuid NOT NULL,
    envio_id uuid NOT NULL,
    destinatario_id uuid NOT NULL,
    email varchar(254) NOT NULL,
    nome varchar(120) NOT NULL,
    token_hash varchar(64),
    expira_em timestamptz,
    revogado_em timestamptz,
    primeiro_acesso timestamptz,
    ultimo_download timestamptz,
    entrega_id uuid,
    desafio_id uuid,
    desafio_hash varchar(64),
    desafio_expira timestamptz,
    tentativas_codigo integer NOT NULL CHECK (tentativas_codigo >= 0),
    janela_desafios timestamptz,
    desafios_na_janela integer NOT NULL CHECK (desafios_na_janela >= 0),
    sessao_hash varchar(64),
    sessao_expira timestamptz,
    UNIQUE (empresa_id,id,destinatario_id),
    UNIQUE (empresa_id,envio_id,destinatario_id),
    FOREIGN KEY (empresa_id,envio_id) REFERENCES registos.faturas_envio(empresa_id,id),
    FOREIGN KEY (empresa_id,destinatario_id) REFERENCES registos.faturas_envio_destinatario(empresa_id,id)
);

CREATE TABLE registos.faturas_envio_outbox (
    id uuid PRIMARY KEY,
    empresa_id uuid NOT NULL,
    destinatario_id uuid NOT NULL,
    convite_id uuid,
    tipo varchar(14) NOT NULL CHECK (tipo IN ('VERIFICACAO','CONVITE','CODIGO')),
    estado varchar(16) NOT NULL CHECK (estado IN ('PENDENTE','A_ENVIAR','ACEITE','ENTREGUE','FALHA','INCERTO','CANCELADO')),
    criado_em timestamptz NOT NULL,
    proxima_em timestamptz NOT NULL,
    repetir_depois timestamptz,
    expira_em timestamptz NOT NULL,
    prova_hash varchar(64),
    publicacoes integer NOT NULL CHECK (publicacoes >= 0),
    tentativas integer NOT NULL CHECK (tentativas >= 0),
    reserva uuid,
    iniciado_em timestamptz,
    prestador_id varchar(100) UNIQUE,
    aceite_em timestamptz,
    entregue_em timestamptz,
    ultimo_evento_em timestamptz,
    erro varchar(48),
    UNIQUE (empresa_id,id,destinatario_id),
    FOREIGN KEY (empresa_id,destinatario_id) REFERENCES registos.faturas_envio_destinatario(empresa_id,id),
    FOREIGN KEY (empresa_id,convite_id,destinatario_id) REFERENCES registos.faturas_envio_convite(empresa_id,id,destinatario_id),
    CHECK ((tipo = 'VERIFICACAO') = (convite_id IS NULL))
);
CREATE INDEX ix_faturas_envio_outbox_pendente ON registos.faturas_envio_outbox(proxima_em,id) WHERE estado='PENDENTE';
CREATE INDEX ix_faturas_envio_outbox_reserva ON registos.faturas_envio_outbox(iniciado_em,id) WHERE estado='A_ENVIAR';

CREATE TABLE registos.faturas_envio_auditoria (
    id uuid PRIMARY KEY,
    empresa_id uuid NOT NULL REFERENCES registos.faturas_empresa(id),
    envio_id uuid,
    destinatario_id uuid,
    autor uuid,
    acao varchar(32) NOT NULL,
    momento timestamptz NOT NULL,
    dados jsonb NOT NULL,
    FOREIGN KEY (empresa_id,envio_id) REFERENCES registos.faturas_envio(empresa_id,id),
    FOREIGN KEY (empresa_id,destinatario_id) REFERENCES registos.faturas_envio_destinatario(empresa_id,id),
    FOREIGN KEY (empresa_id,autor) REFERENCES registos.faturas_membro(empresa_id,user_public_id)
);
CREATE INDEX ix_faturas_envio_auditoria_config ON registos.faturas_envio_auditoria(empresa_id,momento DESC);

CREATE TABLE registos.faturas_envio_evento (
    id varchar(120) PRIMARY KEY,
    prestador_id varchar(100) NOT NULL,
    tipo varchar(40) NOT NULL,
    momento timestamptz NOT NULL,
    chegada timestamptz NOT NULL
);
CREATE INDEX ix_faturas_envio_evento_prestador ON registos.faturas_envio_evento(prestador_id,momento);

ALTER TABLE registos.faturas_envio_destinatario ADD CONSTRAINT fk_faturas_verificacao
    FOREIGN KEY (empresa_id,verificacao_id,id) REFERENCES registos.faturas_envio_outbox(empresa_id,id,destinatario_id);
ALTER TABLE registos.faturas_envio_convite ADD CONSTRAINT fk_faturas_entrega
    FOREIGN KEY (empresa_id,entrega_id,destinatario_id) REFERENCES registos.faturas_envio_outbox(empresa_id,id,destinatario_id);
ALTER TABLE registos.faturas_envio_convite ADD CONSTRAINT fk_faturas_desafio
    FOREIGN KEY (empresa_id,desafio_id,destinatario_id) REFERENCES registos.faturas_envio_outbox(empresa_id,id,destinatario_id);
