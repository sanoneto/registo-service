BEGIN READ ONLY;
DO $$
BEGIN
 IF (select md5(string_agg(concat_ws('|',src,installed_rank,version,type,script,coalesce(checksum,0),success),';' order by src,installed_rank)) from (select 'p' src,* from public.flyway_schema_history union all select 'r',* from proact_release.flyway_schema_history) h) IS DISTINCT FROM '4017d0f8b775124faa6dc5ee126c48fd' OR NOT has_schema_privilege('pa_horas_backend','registos','USAGE') OR NOT has_table_privilege('pa_horas_backend','registos.faturas_empresa','SELECT') OR NOT has_table_privilege('pa_horas_backend','registos.faturas_membro','SELECT') THEN
 RAISE EXCEPTION 'Historico ou permissoes divergentes';
 END IF;
END $$;
COMMIT;
