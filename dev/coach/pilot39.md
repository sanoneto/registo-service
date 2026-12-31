# Piloto interno do Coach local em DEV

Desligado por defeito. Usar apenas numa instância isolada, com PostgreSQL DEV, V56, Training e autenticação DEV. Sem chamadas de IA ou faturação. O piloto substitui a elegibilidade comercial do Coach apenas nesta instância. Não confere direitos de Training nem de Nutrition. A expiração de um direito subjacente pode impedir o acesso antes do fim do piloto.

## Preparação pelo operador

1. Confirmar o destino DEV e aplicar `dev/coach/pilot39.sql` uma vez como proprietário, fora do Flyway. O serviço apenas lê a vista. O script não inscreve ninguém.
2. Confirmar o UUID público único na identidade DEV. O backend compara o UUID configurado com a sessão autenticada e verifica também o nome devolvido pelo serviço de identidade. Não guardar identificadores reais em Git.
3. Exigir verificação de maioridade por responsável autorizado. Usar uma prova V56 nova, exclusiva e válida, emitida após verificação efetiva. Não copiar documentos, datas de nascimento ou provas de produção. Sem prova, parar.
4. Apenas na abertura autorizada do piloto, executar a instrução parametrizada abaixo como operador. Exigir exatamente uma linha inserida. O relógio PostgreSQL inicia 720 horas contínuas nesse instante. Não repetir, alterar a data nem recriar a tabela.

```sql
INSERT INTO coach_local.dev_pilot(account_key,proof_id)
SELECT account_key,proof_id FROM coach_local.adult
WHERE account_key=encode(sha256(convert_to('COACH_LOCAL/'||CAST(:public_id AS uuid)::text,'UTF8')),'hex')
  AND proof_id=CAST(:verified_proof AS uuid) AND verified_until>clock_timestamp()
  AND NOT EXISTS (SELECT FROM coach_local.privacy_event v WHERE v.proof_id=adult.proof_id);
```

5. Configurar exclusivamente o perfil ativo `dev`, `COACH_LOCAL_PILOT_ENABLED=true`, `COACH_LOCAL_ACCOUNTS=<único UUID DEV>` e `COACH_LOCAL_ENABLED=true`. Manter o produto comercial vazio. A janela do piloto é independente da janela comercial. Desativar a saída para fornecedores de IA.
6. Com um plano próprio, aprovado e válido, usar o fluxo de privacidade existente. O titular decide explicitamente após ler o aviso. Não inserir consentimento por SQL. O histórico exige uma decisão ativa para a prova da inscrição. O diário continua opcional.

## Verificação no Windows e decisão do titular

O responsável autorizado usa `dev/coach/verify39.ps1` no Docker Desktop local, apenas depois de confirmar a identidade e a maioridade por um processo aprovado. O operador precisa de acesso administrativo ao ambiente isolado. O script compara a identidade de cliente DEV com a do ambiente isolado e recusa um perfil profissional. Não copia o utilizador nem os planos. Não registar documentos, data de nascimento ou identificadores na Issue. A prova de 35 dias não prolonga a inscrição. Não emitir se o piloto não puder começar nos próximos cinco dias.

No frontend DEV em modo `coach-dev`, abrir Perfil → Privacidade do Coach local → Verificar maioridade e acesso. A consulta não grava uma decisão. Após inscrição única e validação do plano, o titular pode recusar com «Agora não» ou marcar a caixa e escolher «Confirmar autorização». O diário alimentar continua a exigir uma escolha separada. «Retirar autorização do resumo» interrompe a utilização do histórico. A inscrição expira 720 horas após a inserção, mesmo que o titular só dê consentimento mais tarde.

## Contexto pessoal de especialista em DEV

Para a única identidade configurada, manter o papel ESPECIALISTA e definir também
`COACH_LOCAL_PILOT_PERSONAL=true` no backend e `VITE_COACH_PERSONAL=true` no servidor Vite
em modo `coach-dev`, juntamente com `COACH_ISOLATED_DEV=true` e `VITE_COACH_LOCAL=true`.
Não colocar o identificador no frontend. Manter apenas o perfil Spring dev.
Confirmar a correspondência do UUID no serviço de identidade DEV e na instância isolada,
e a existência de plano pessoal aprovado por outro especialista antes de emitir prova.
Não importar fichas profissionais nem criar direitos para preencher ausências.

Neste contexto o verificador usa `verify39.ps1 -Personal` após a confirmação independente.
O modo normal continua reservado aos perfis de cliente. O titular abre
Perfil → Coach · Área pessoal → Verificar maioridade e acesso e decide se autoriza
o resumo. Cada consulta exige contexto pessoal, nome verificado e UUID da sessão.
Apenas os planos associados ao titular são selecionáveis. O diário exige opção
explícita e os direitos Nutrition habituais. Fechar a área pessoal descarta a seleção.
Ao desligar o Coach conservar as opções do piloto, UUID e painel de privacidade
para permitir a retirada. A expiração de 720 horas não depende do frontend.

## Encerramento

A retirada do consentimento bloqueia o histórico. Uma nova decisão nunca reinicia o prazo. Para encerrar antecipadamente, o operador executa `UPDATE coach_local.dev_pilot SET revoked_at=clock_timestamp() WHERE revoked_at IS NULL`. Desligar o Coach local mantendo o serviço de privacidade. Após o encerramento definitivo, retirar os objetos exclusivos do piloto e a configuração de DEV pelo processo de limpeza do ambiente. Não restaurar o acesso apagando a inscrição. Não tocar na V56, em planos ou subscrições.

## Teste dirigido

Usar um cluster PostgreSQL 17 descartável e vazio em localhost, utilizador local dev, base postgres, variável PG39_EMPTY_DEV_PORT definida para a porta isolada. Executar `mvn -Dtest=CoachInternalPilotTest package`. Descartar o cluster. As relações Training e a autenticação são sintéticas. O teste não utiliza contas reais.
