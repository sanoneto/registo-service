param([string]$Runtime)
$ErrorActionPreference='Stop'
$root=Resolve-Path "$PSScriptRoot/../../.."
$dir=Split-Path $PSScriptRoot
$files=@(Get-ChildItem "$dir/sql" -Force)
if($files.Count -ne 4 -or ($files | Where-Object LinkType) -or (Compare-Object @('V40__expired_module_trials.sql','V41__business_workspace.sql','V42__personal_access.sql','V43__vault_and_hours_access.sql') @($files.Name) -CaseSensitive)){throw 'SQL fora da lista'}
$manifest=Get-Content "$PSScriptRoot/SHA256SUMS"
$expected=@('sql/V40__expired_module_trials.sql','sql/V41__business_workspace.sql','sql/V42__personal_access.sql','sql/V43__vault_and_hours_access.sql','preflight.sql','dev39/V39.schema.sql','dev39/bootstrap.ps1','dev39/open.sql','dev39/seal.sql','dev39/check.sql','dev39/flyway.conf','dev39/coolify.dev.yml','dev39/lab.ps1','dev39/revoke-proposal.sql')
if(Compare-Object $expected @($manifest | ForEach-Object {($_ -split '  ',2)[1]}) -CaseSensitive){throw 'Manifesto incompleto'}
foreach($line in $manifest){
 $sha,$path=$line -split '  ',2
 $bytes=[Text.Encoding]::UTF8.GetBytes([IO.File]::ReadAllText("$dir/$path").Replace("`r`n","`n"))
 if([Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($bytes)) -ne $sha){throw "Digest divergente $path"}
}
foreach($file in Get-ChildItem "$root/src/main/resources/application*.yaml"){
 if((Get-Content $file -Raw) -notmatch '(?m)^  flyway:\s*\r?\n    enabled: false\s*$'){throw "Flyway Spring ativo em $file"}
}
if($Runtime){
 $info=(docker inspect $Runtime | ConvertFrom-Json)[0]
 if(!$info -or $info.HostConfig.NetworkMode -ne 'rc39-lab'){throw 'Fora do DEV'}
 $envs=$info.Config.Env
 foreach($item in 'SPRING_FLYWAY_ENABLED=false','SPRING_SQL_INIT_MODE=never','SPRING_JPA_HIBERNATE_DDL_AUTO=none'){
  if($item -cnotin $envs){throw 'Configuração Spring inválida'}
 }
 if(($envs + $info.Args) -match '(?i)^(FLYWAY_|SPRING_APPLICATION_JSON=|SPRING_CONFIG_|SPRING_FLYWAY_(?!ENABLED=false$))|spring\.flyway\.(?!enabled=false$)|rc39_migrate|pa_horas_ddl'){throw 'Override proibido'}
}
'DEV guard OK'
