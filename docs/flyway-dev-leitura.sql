\set ON_ERROR_STOP on
BEGIN TRANSACTION READ ONLY;
SET LOCAL statement_timeout = '10s';

SELECT current_database() AS base, current_user AS utilizador,
       current_setting('server_version') AS versao_postgresql,
       current_setting('transaction_read_only') AS leitura;

SELECT n.nspname AS esquema, c.relname AS tabela
FROM pg_catalog.pg_class c
JOIN pg_catalog.pg_namespace n ON n.oid = c.relnamespace
WHERE c.relkind IN ('r', 'p') AND c.relname = 'flyway_schema_history'
ORDER BY n.nspname;

-- O esquema efetivo é descoberto. Identificadores são escapados pelo PostgreSQL.
SELECT format(
    'SELECT %L AS esquema, installed_rank, version, description, type, checksum, success, installed_on
     FROM %I.flyway_schema_history
     WHERE version IN (''8'',''9'',''10'',''11'',''12'') OR NOT success
     ORDER BY installed_rank',
    n.nspname, n.nspname)
FROM pg_catalog.pg_class c
JOIN pg_catalog.pg_namespace n ON n.oid = c.relnamespace
WHERE c.relkind IN ('r', 'p') AND c.relname = 'flyway_schema_history'
ORDER BY n.nspname
\gexec

SELECT to_regclass('registos.faturas_empresa') AS v9_empresas,
       to_regclass('registos.faturas_fatura') AS v10_arquivo,
       to_regclass('registos.faturas_exportacao') AS v11_exportacao,
       to_regclass('registos.faturas_envio_outbox') AS v12_outbox;

ROLLBACK;
