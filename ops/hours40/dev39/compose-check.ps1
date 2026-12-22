param([Parameter(Mandatory)][string]$BaseFile)
$ErrorActionPreference='Stop'
$PSNativeCommandUseErrorActionPreference=$true
& "$PSScriptRoot/guard.ps1"
$config=docker compose -f $BaseFile -f "$PSScriptRoot/coolify.dev.yml" config --format json | ConvertFrom-Json
foreach($name in 'auth','backend','billing','email','gateway'){
 $service=$config.services.$name
 $e=$service.environment
 if(!$service.image -or $e.SPRING_FLYWAY_ENABLED -cne 'false' -or $e.SPRING_SQL_INIT_MODE -cne 'never' -or $e.SPRING_JPA_HIBERNATE_DDL_AUTO -cne 'none'){throw "Spring divergente em $name"}
}
foreach($entry in $config.services.psobject.Properties){
 $s=$entry.Value
 if($entry.Name -match 'flyway|migrat' -or $s.image -match 'flyway' -or
  ($s.environment.psobject.Properties.Name -match '^(FLYWAY_|SPRING_CONFIG_|SPRING_APPLICATION_JSON$|SPRING_FLYWAY_(?!ENABLED$))') -or
  (($s | ConvertTo-Json -Compress -Depth 20) -match 'rc39_migrate|pa_horas_ddl|proact_release|flyway/sql|spring\.flyway\.(?!enabled=false)|/db/migration|hours39')){
   throw "Segundo executor ou configuração proibida em $($entry.Name)"
 }
}
'Compose DEV validado'
