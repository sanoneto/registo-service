#requires -Version 7.4
param([switch]$Personal)
$roles=if ($Personal) { "('ESPECIALISTA')" } else { "('USER','ESTAGIARIO')" }
# Executar apenas pelo verificador autorizado no Windows DEV.
$ErrorActionPreference='Stop'
$target='coach39win-476d180'
if ((docker context show) -ne 'desktop-linux' -or $env:DOCKER_HOST -or $env:DOCKER_CONTEXT) { throw 'É necessário Docker Desktop local.' }
$id=docker inspect -f '{{.Id}}' $target
if ($LASTEXITCODE -or (docker inspect -f '{{.HostConfig.NetworkMode}}' $id) -ne 'none') { throw 'Destino sem isolamento.' }
function Read-PilotSubject {
    $query="SELECT public_id FROM auth.tb_users WHERE encode(sha256(convert_to('COACH_LOCAL/'||username,'UTF8')),'hex')='1392e6f55f191c4d210aff13736c2b26696dd3b5adbf862fe4135e7845d939bd' AND role::text IN $roles AND (SELECT count(*) FROM auth.tb_users WHERE encode(sha256(convert_to('COACH_LOCAL/'||username,'UTF8')),'hex')='1392e6f55f191c4d210aff13736c2b26696dd3b5adbf862fe4135e7845d939bd')=1"
    $value=$query | docker exec -i horas_postgres sh -c 'psql -XAtq -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
    if ($LASTEXITCODE -or @($value).Count -ne 1 -or $value -notmatch '^[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}$') { throw 'Sem identidade de cliente DEV única e elegível.' }
    return [guid]$value
}
$subject=Read-PilotSubject
Write-Host 'Verificação independente de maioridade · DEV'
Write-Host 'Só prossiga se for o responsável autorizado e tiver confirmado a identidade do titular e a idade de 18 anos ou mais por um meio aprovado. Uma declaração do titular não basta.'
Write-Host 'Não introduza documentos, nomes ou datas de nascimento. Esta operação não inicia o piloto nem dá consentimento.'
if ((Read-Host 'Escreva MAIORIDADE VERIFICADA para emitir a prova ou prima Enter para cancelar') -cne 'MAIORIDADE VERIFICADA') { return }
if ((Read-PilotSubject) -ne $subject) { throw 'A identidade mudou.' }
@"
BEGIN;
SET LOCAL search_path=pg_catalog,pg_temp;
SELECT id FROM coach_local.privacy_lock WHERE id=1 FOR UPDATE;
DO `$verify`$
BEGIN
 IF NOT EXISTS (SELECT FROM coach_local.privacy_lock WHERE id=1)
    OR EXISTS (SELECT FROM coach_local.dev_pilot)
    OR EXISTS (SELECT FROM coach_local.adult)
    OR NOT EXISTS (SELECT FROM auth.tb_users WHERE public_id='$subject'::uuid AND encode(sha256(convert_to('COACH_LOCAL/'||username,'UTF8')),'hex')='1392e6f55f191c4d210aff13736c2b26696dd3b5adbf862fe4135e7845d939bd' AND role::text IN $roles)
 THEN RAISE EXCEPTION 'Verificação indisponível'; END IF;
 INSERT INTO coach_local.adult(account_key,proof_id,verified_until)
 VALUES(encode(sha256(convert_to('COACH_LOCAL/'||'$subject'::uuid::text,'UTF8')),'hex'),gen_random_uuid(),clock_timestamp()+interval '35 days');
END
`$verify`$;
COMMIT;
"@ | docker exec -i $id psql -Xq -v ON_ERROR_STOP=1 -U postgres -d postgres
if ($LASTEXITCODE) {throw 'Não foi possível confirmar a emissão.'}
Write-Host 'Prova registada. A inscrição e o consentimento continuam pendentes.'
