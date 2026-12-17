CREATE TABLE registos.faturas_empresa (
    id uuid PRIMARY KEY,
    denominacao varchar(200) NOT NULL CHECK (btrim(denominacao) <> ''),
    nif varchar(9) NOT NULL UNIQUE CHECK (nif ~ '^[0-9]{9}$')
);

CREATE TABLE registos.faturas_membro (
    id uuid PRIMARY KEY,
    empresa_id uuid NOT NULL REFERENCES registos.faturas_empresa (id),
    user_public_id uuid NOT NULL,
    papel varchar(20) NOT NULL CHECK (papel IN ('PROPRIETARIO', 'GESTOR', 'OPERADOR', 'LEITOR')),
    ativo boolean NOT NULL,
    CONSTRAINT uq_faturas_membro_empresa_utilizador UNIQUE (empresa_id, user_public_id)
);

CREATE INDEX ix_faturas_membro_utilizador_ativo
    ON registos.faturas_membro (user_public_id, empresa_id) WHERE ativo;

CREATE TABLE registos.faturas_membro_auditoria (
    id uuid PRIMARY KEY,
    empresa_id uuid NOT NULL,
    autor_user_public_id uuid NOT NULL,
    membro_user_public_id uuid NOT NULL,
    papel_anterior varchar(20) CHECK (papel_anterior IN ('PROPRIETARIO', 'GESTOR', 'OPERADOR', 'LEITOR')),
    papel_atual varchar(20) CHECK (papel_atual IN ('PROPRIETARIO', 'GESTOR', 'OPERADOR', 'LEITOR')),
    ocorrido_em timestamptz NOT NULL,
    CONSTRAINT ck_faturas_auditoria_alteracao CHECK (papel_anterior IS DISTINCT FROM papel_atual),
    CONSTRAINT fk_faturas_auditoria_autor
        FOREIGN KEY (empresa_id, autor_user_public_id) REFERENCES registos.faturas_membro (empresa_id, user_public_id),
    CONSTRAINT fk_faturas_auditoria_membro
        FOREIGN KEY (empresa_id, membro_user_public_id) REFERENCES registos.faturas_membro (empresa_id, user_public_id)
);

CREATE INDEX ix_faturas_auditoria_empresa_data ON registos.faturas_membro_auditoria (empresa_id, ocorrido_em);
