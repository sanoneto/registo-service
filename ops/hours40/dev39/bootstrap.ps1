# Fonte restaurada V39 e destino vazio, ambos descartáveis, em RAM e sem rede.
param([Parameter(Mandatory)][string]$SourceId,[Parameter(Mandatory)][string]$TargetId)
$ErrorActionPreference='Stop'
$PSNativeCommandUseErrorActionPreference=$true
if($SourceId -eq $TargetId){throw 'Bases iguais'}
foreach($id in $SourceId,$TargetId){
 if($id -notmatch '^[a-f0-9]{64}$'){throw 'ID inválido'}
 $c=(docker inspect $id | ConvertFrom-Json)[0]
 if($c.HostConfig.NetworkMode -ne 'none' -or !$c.HostConfig.Tmpfs.'/var/lib/postgresql/data' -or $c.Image -ne 'sha256:af0fdbc877fc571fd90e131fc083cd84b6ab35e2123a34192592c016cffb8428'){throw 'Exige PostgreSQL 17 DEV em RAM e sem rede'}
}
Get-Content "$PSScriptRoot/../preflight.sql" -Raw | docker exec -i $SourceId psql -X -U user_postgres -d postgres -v ON_ERROR_STOP=1
if((docker exec $TargetId psql -XAt -U user_postgres -d postgres -c "select count(*) from pg_namespace where nspname not like 'pg_%' and nspname not in ('information_schema','public')") -ne '0'){throw 'Destino não vazio'}
docker exec $TargetId psql -Xq -U user_postgres -d postgres -v ON_ERROR_STOP=1 -c 'CREATE ROLE pa_backup_pg NOLOGIN; CREATE ROLE pa_backup_planos NOLOGIN; CREATE ROLE pa_horas_auth NOLOGIN; CREATE ROLE pa_horas_backend NOLOGIN; CREATE ROLE pa_horas_billing NOLOGIN; CREATE ROLE pa_horas_ddl NOLOGIN; CREATE ROLE pa_horas_email NOLOGIN; CREATE ROLE pa_horas_identity NOLOGIN;'
docker exec $SourceId pg_dump -U user_postgres -d postgres --schema-only | docker exec -i $TargetId psql -Xq -1 -U user_postgres -d postgres -v ON_ERROR_STOP=1 > $null
& "$PSScriptRoot/lab.ps1" fresh $TargetId
