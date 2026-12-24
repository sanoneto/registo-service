BEGIN READ ONLY;
DO $gate$
BEGIN
 IF (SELECT count(*) FROM rc39.flyway_schema_history)<>7
 OR EXISTS(SELECT FROM rc39.flyway_schema_history WHERE NOT success)
 OR NOT EXISTS(SELECT FROM rc39.flyway_schema_history WHERE version='44' AND checksum=214628195)
 OR NOT EXISTS(SELECT FROM rc39.flyway_schema_history WHERE version='45' AND checksum=711037811)
 OR EXISTS(SELECT FROM registos.planos WHERE cliente_id IS NOT NULL OR aprovado_em IS NOT NULL OR aprovado_por IS NOT NULL)
 OR NOT EXISTS(SELECT FROM pg_constraint WHERE conrelid='registos.planos'::regclass
              AND conname='planos_aprovacao_coerente' AND convalidated)
 OR to_regclass('registos.planos_cliente_id_idx') IS NULL
 THEN RAISE EXCEPTION 'Verificação pós-migração falhou. Não abrir escritas.'; END IF;
END $gate$;
ROLLBACK;