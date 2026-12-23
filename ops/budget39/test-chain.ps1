$ErrorActionPreference='Stop'
$PSNativeCommandUseErrorActionPreference=$true
if((docker context show) -ne 'desktop-linux'){throw 'Exige o Docker Desktop local'}
Set-Location (Resolve-Path "$PSScriptRoot/../..")
$base=(Resolve-Path ops/hours40/dev39).Path
& "$base/guard.ps1"
$dir=(New-Item -ItemType Directory -Path (Join-Path ([IO.Path]::GetTempPath()) ("orcamento-lab-"+[guid]::NewGuid().ToString('N')))).FullName
Copy-Item ops/budget39/sql/V39_1*.sql $dir
$db=docker run --pull never --rm -d --network none --tmpfs /var/lib/postgresql/data -e POSTGRES_USER=user_postgres -e POSTGRES_HOST_AUTH_METHOD=trust postgres@sha256:af0fdbc877fc571fd90e131fc083cd84b6ab35e2123a34192592c016cffb8428
if($db -notmatch '^[0-9a-f]{64}$'){throw 'DEV'}
function Run-DevSql([string]$sql){ $sql | docker exec -i $db psql -XqAt -v ON_ERROR_STOP=1 -U user_postgres -d postgres }
function Run-DevFlyway([string]$action,[string]$target){
 docker run --pull never --rm --network "container:$db" --mount "type=bind,source=$dir,target=/flyway/sql,readonly" --mount "type=bind,source=$base/flyway.conf,target=/flyway/conf/flyway.conf,readonly" flyway/flyway@sha256:8ace7d9825bb3ad1d6e14ee27b3a830b638ac841ba424b99b2d92aa65a99d484 '-url=jdbc:postgresql://127.0.0.1:5432/postgres' -user=rc39_migrate "-target=$target" $action | Select-Object -Last 2
}
try{
 Start-Sleep 4
 if((docker inspect --format '{{.HostConfig.NetworkMode}}' $db) -ne 'none'){throw 'Rede inesperada'}
 Run-DevSql (((Get-Content "$base/bootstrap.ps1")[9] -split "-c '")[1].TrimEnd("'"))
 Run-DevSql (Get-Content "$base/V39.schema.sql" -Raw) | Out-Null
 Run-DevSql (Get-Content "$base/open.sql" -Raw)
 Run-DevSql "GRANT TRIGGER ON public.orcamentos_mensais TO rc39_migrate;"
 Run-DevFlyway baseline 39.1
 Run-DevFlyway migrate 39.1
 Run-DevSql "REVOKE TRIGGER ON public.orcamentos_mensais FROM rc39_migrate; REVOKE CREATE ON SCHEMA registos FROM rc39_migrate;"
 Run-DevSql "SET ROLE pa_horas_backend; SELECT count(*) FROM registos.orcamento_catalogo_nif; SELECT has_schema_privilege(current_user,'registos','CREATE'),has_table_privilege(current_user,'public.orcamentos_mensais','TRIGGER'); INSERT INTO public.orcamentos_mensais(user_public_id,mes_referencia,snapshot_json) VALUES('35042919-6344-46bf-94fe-394546553163','2098-01','{}'); UPDATE public.orcamentos_mensais SET snapshot_json='{`"incomes`":[]}' WHERE mes_referencia='2098-01'; SELECT count(*) FROM registos.orcamento_versoes;"
 Copy-Item ops/hours40/sql/V4*.sql $dir
 Run-DevSql "GRANT CREATE ON SCHEMA registos TO rc39_migrate;"
 Run-DevFlyway migrate 43
 Run-DevFlyway validate 43
 Run-DevSql (Get-Content "$base/seal.sql" -Raw)
 Run-DevSql (Get-Content "$PSScriptRoot/check-chain.sql" -Raw)
 Run-DevSql "SELECT version,success FROM rc39.flyway_schema_history ORDER BY installed_rank;"
 $counts=Run-DevSql "SELECT count(*),count(distinct nif),(SELECT count(*) FROM registos.orcamento_catalogo_fontes),(SELECT count(*) FROM registos.orcamento_versoes) FROM registos.orcamento_catalogo_nif;"
 if($counts -ne '325|325|325|1'){throw 'Catálogo ou arquivo divergente'}
}finally{docker stop --timeout 8 $db | Out-Null}
