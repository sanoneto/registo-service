param([ValidateSet("fresh","upgrade")]$Mode,[string]$Container)
$ErrorActionPreference='Stop'
$PSNativeCommandUseErrorActionPreference=$true
$base=$PSScriptRoot
$hours=Split-Path $base
if(!$Mode -or $Container -notmatch '^(rc39-db|[a-f0-9]{64})$'){throw 'DEV only'}
$info=(docker inspect $Container | ConvertFrom-Json)[0]
if($info.Config.Image -notmatch '^postgres(:17-alpine|@sha256:af0fdbc877fc571fd90e131fc083cd84b6ab35e2123a34192592c016cffb8428)$' -or $info.HostConfig.NetworkMode -notin 'none','rc39-lab' -or !$info.HostConfig.Tmpfs.'/var/lib/postgresql/data' -or $info.HostConfig.PortBindings.psobject.Properties.Count -gt 0){throw 'Isolamento DEV inválido'}
if($info.HostConfig.NetworkMode -eq 'rc39-lab' -and (docker network inspect rc39-lab --format '{{.Internal}}') -ne 'true'){throw 'Rede externa'}
$id=$info.Id
function Invoke-LabSql([string]$text){
 $text | docker exec -i $id psql -X -qAt -U user_postgres -d postgres -v ON_ERROR_STOP=1
}
function Invoke-LabFlyway([string]$action){
 docker run --pull never --rm --network "container:$id" --mount "type=bind,source=$hours/sql,target=/flyway/sql,readonly" --mount "type=bind,source=$base/flyway.conf,target=/flyway/conf/flyway.conf,readonly" flyway/flyway@sha256:8ace7d9825bb3ad1d6e14ee27b3a830b638ac841ba424b99b2d92aa65a99d484 '-url=jdbc:postgresql://127.0.0.1:5432/postgres' -user=rc39_migrate $action
}
$null=& "$base/guard.ps1"
function Get-LabStructure {
 $struct=docker exec $id pg_dump -U user_postgres -d postgres --schema-only --exclude-schema=rc39 | Where-Object {$_ -notmatch '^\\(un)?restrict '}
 [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData([Text.Encoding]::UTF8.GetBytes(($struct -join [char]10))))
}
function Get-LabHistory {
 $rows=Invoke-LabSql 'select row_to_json(h) from public.flyway_schema_history h order by installed_rank;select row_to_json(h) from proact_release.flyway_schema_history h order by installed_rank'
 [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData([Text.Encoding]::UTF8.GetBytes(($rows -join [char]10))))
}
if((Get-LabStructure) -ne '5F7B6EED294E587021CBA6C52DC82756EED1C2D42BD6B8F2CD2E03CCD237FD57'){throw 'Estrutura diferente de V39'}
$prior=Get-LabHistory
if((Invoke-LabSql "select not exists(select from pg_roles where rolname='pa_horas_ddl' and rolcanlogin) and not exists(select from pg_stat_activity where datname=current_database() and backend_type='client backend' and pid<>pg_backend_pid())") -ne 't'){throw 'Exige manutenção exclusiva'}

if((Invoke-LabSql "select to_regnamespace('rc39') is null and to_regclass('registos.expired_module_trials') is null") -ne 't'){throw 'Linha divergente ou já instalada'}
if($Mode -eq 'upgrade'){Invoke-LabSql (Get-Content "$hours/preflight.sql" -Raw)}
elseif((Invoke-LabSql 'select not exists(table public.flyway_schema_history) and not exists(table proact_release.flyway_schema_history)') -ne 't'){throw 'Base não vazia'}
Invoke-LabSql (Get-Content "$base/open.sql" -Raw)
try{
 Invoke-LabFlyway baseline
 Invoke-LabFlyway migrate
 Invoke-LabFlyway validate
 Invoke-LabSql (Get-Content "$base/seal.sql" -Raw)
}finally{
 Invoke-LabSql 'ALTER ROLE rc39_migrate NOLOGIN; REVOKE CREATE ON SCHEMA registos FROM rc39_migrate, rc39_views;'
}

Invoke-LabSql (Get-Content "$base/check.sql" -Raw)
if($prior -ne (Get-LabHistory)){throw 'Histórico alterado'}
"Histórico preservado $prior"
"Esquema final $(Get-LabStructure)"
