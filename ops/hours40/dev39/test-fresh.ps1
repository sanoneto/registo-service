# Runner de CI sem rede nem volumes persistentes. As imagens são pré-carregadas por digest.
$ErrorActionPreference='Stop'
$PSNativeCommandUseErrorActionPreference=$true
$id=docker run --pull never --rm -d --network none --log-driver none --tmpfs /var/lib/postgresql/data:rw,size=768m -e POSTGRES_USER=user_postgres -e POSTGRES_HOST_AUTH_METHOD=trust postgres@sha256:af0fdbc877fc571fd90e131fc083cd84b6ab35e2123a34192592c016cffb8428
if($id -notmatch '^[a-f0-9]{64}$'){throw 'Contentor inválido'}
try{
 $ready=$false
 for($n=0;$n -lt 45;$n++){
  try{docker exec $id pg_isready -U user_postgres -d postgres -h 127.0.0.1 | Out-Null;$ready=$true;break}catch{Start-Sleep 1}
 }
 if(!$ready){throw 'Postgres indisponível'}
 $result=& "$PSScriptRoot/bootstrap.ps1" -TargetId $id
 $result
 if('Esquema final F3811F82FB4C081D44EC6E61B5DE061438F2EFCB58848A53A97430FEDEFB3091' -notin $result){throw 'Estrutura final divergente'}
 $reject=$false
 try{& "$PSScriptRoot/lab.ps1" fresh $id}catch{if($_.Exception.Message -like 'Estrutura diferente*' -or $_.Exception.Message -like 'Linha divergente*'){$reject=$true}else{throw}}
 if(!$reject){throw 'Segunda baseline aceite'}
 'Segunda baseline rejeitada'
}finally{docker stop $id | Out-Null}
