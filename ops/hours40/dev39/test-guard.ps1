param()
$ErrorActionPreference='Stop'
& "$PSScriptRoot/guard.ps1"
$root=Resolve-Path "$PSScriptRoot/../../.."
$tmp=Join-Path ([IO.Path]::GetTempPath()) ("rc39-"+[guid]::NewGuid())
$copy="$tmp/ops/hours40"
New-Item -ItemType Directory -Path "$tmp/ops","$tmp/src/main/resources" -Force | Out-Null
Copy-Item "$root/ops/hours40" "$tmp/ops" -Recurse
Copy-Item "$root/src/main/resources/application*.yaml" "$tmp/src/main/resources"
function Assert-Rejection([string]$message){
 try{ & "$copy/dev39/guard.ps1" }catch{if($_.Exception.Message -like "$message*"){return};throw}
 throw "Controlo falhou $message"
}
Set-Content "$tmp/src/main/resources/application-unsafe.yaml" "spring:`n  flyway:`n    enabled: true"
Assert-Rejection 'Flyway Spring ativo'
Add-Content "$copy/dev39/flyway.conf" 'flyway.schemas=proact_release'
Assert-Rejection 'Digest divergente'
Set-Content "$copy/sql/V39__unexpected.sql" 'select 1;'
Assert-Rejection 'SQL fora da lista'
'3 rejeições verificadas'
& "$PSScriptRoot/compose-check.ps1" "$PSScriptRoot/fixture.yml"
Copy-Item "$PSScriptRoot/fixture.yml" "$tmp/conflict.yml"
Add-Content "$tmp/conflict.yml" '  old-migration: {image: "flyway/flyway:11.7.2"}'
$blocked=$false
try{& "$PSScriptRoot/compose-check.ps1" "$tmp/conflict.yml"}catch{if($_.Exception.Message -like 'Segundo executor*'){$blocked=$true}else{throw}}
if(!$blocked){throw 'Segundo executor aceite'}
'Segundo executor rejeitado'
