# Gestão de Faturas · Empresas e autorização

## Contrato HTTP

Todas as rotas abaixo são relativas a `/api/v1/empresas`. Exigem um token de acesso assinado, dentro da validade, com o `userPublicId` UUID emitido pelo serviço de autenticação. O gateway preserva o token verificado. O serviço de registos volta a validá-lo e usa o UUID assinado como identidade.

| Método | Caminho | Resultado |
| --- | --- | --- |
| GET | Caminho base | Empresas em que a conta tem pertença ativa, papel e permissões. |
| GET | `/aprovisionamento` | Indica se a conta da sessão está explicitamente autorizada a criar empresas. |
| POST | Caminho base | Cria a empresa para uma conta autorizada, atribui-lhe o primeiro papel de proprietário e regista a auditoria. |
| GET | `/{empresaId}` | Dados da empresa e permissões da conta nessa empresa. |
| GET | `/{empresaId}/membros` | Membros ativos e revogados, visíveis aos proprietários. |
| PUT | `/{empresaId}/membros/{userPublicId}` | Atribui ou reativa a pertença com o papel indicado no corpo, por exemplo `{"papel":"LEITOR"}`. |
| DELETE | `/{empresaId}/membros/{userPublicId}` | Revoga a pertença e devolve 204. Repetir a revogação tem o mesmo resultado. |

Um token ausente ou inválido recebe 401. A falta de pertença ativa ou de permissão recebe 403, incluindo para um UUID de empresa inexistente nas operações sobre uma empresa. Um identificador ou papel inválido recebe 400. Remover ou despromover o último proprietário recebe 409 com o código `ULTIMO_PROPRIETARIO`.

| Papel | Permissões |
| --- | --- |
| PROPRIETARIO | Consultar, validar, exportar, enviar e gerir membros |
| GESTOR | Consultar, validar, exportar e enviar |
| OPERADOR | Consultar e validar |
| LEITOR | Consultar |

Os papéis são próprios de cada empresa. A Fase 1 aplica as permissões de consulta e gestão de membros. As restantes permissões ficam disponíveis no contrato para os endpoints das fases seguintes.

## Persistência e aprovisionamento

A V9 acrescenta `registos.faturas_empresa`, `registos.faturas_membro` e `registos.faturas_membro_auditoria`. A chave de pertença é a combinação de empresa e conta. As chaves estrangeiras compostas do histórico impedem associar autor ou membro à empresa errada. Consultas e mutações incluem o âmbito de empresa ou de conta conforme a operação. O isolamento ao nível de linhas depende das consultas autorizadas da aplicação e das restrições relacionais. A V9 não introduz políticas PostgreSQL RLS.

A empresa e o primeiro proprietário são aprovisionados por um operador autorizado, numa transação única, após validar o controlo da entidade e confirmar o UUID da conta em auth. Registar o responsável e a decisão de aprovisionamento no processo operacional. A API recebe UUIDs de contas já confirmadas pelo proprietário. Como a identidade vem de outro serviço, não existe uma chave estrangeira para auth nem validação remota de existência no PUT. Um UUID desconhecido não pode ser usado para iniciar sessão nesta API.

O aprovisionamento autenticado pela interface é opcional. Configurar a lista de UUIDs confirmados em `faturas.provisionamento.contas` (`FATURAS_PROVISIONAMENTO_CONTAS`, separada por vírgulas) apenas após validar quem pode criar empresas no ambiente. Por defeito a lista está vazia, incluindo para administradores globais. O pedido recebe apenas denominação e NIF. O proprietário inicial é o ator autenticado. A criação e auditoria são atómicas e o NIF único impede duplicação por pedidos concorrentes.

A gestão de membros bloqueia a linha da empresa, volta a verificar a autorização após adquirir o bloqueio e grava o histórico na mesma transação da alteração. A revogação preserva o histórico e remove o acesso nos pedidos seguintes. As reentregas de uma operação que já produziu o estado pedido não criam nova entrada de auditoria.

Confirmar o histórico Flyway e a existência do esquema `registos` no destino antes de executar a V9. A configuração existente de execução de Flyway permanece intacta. A verificação de integração aplica a V9 sobre uma base descartável com referência sintética na V8. Não usar a referência sintética para aprovisionar uma base de aplicação. Configurar a chave JWT no backend por ambiente, usando o mecanismo de segredos já existente e a mesma chave confiável da autenticação. A chave usada nos testes é exclusiva das fixtures.

## Validação local

Executar `mvnw.cmd test` nos repositórios de registos e gateway. Para o teste PostgreSQL, criar uma instância PostgreSQL descartável e acessível apenas por loopback, com base vazia `faturas_fase1_test` e utilizador de teste `postgres`. O teste especializado espera acesso de fixture sem palavra-passe e cria o seu esquema e histórico Flyway. Executar no serviço de registos:

```powershell
.\mvnw.cmd "-Dfaturas.pg.port=<porta-local>" "-Dtest=EmpresaPostgresIntegrationTest" test
```

O teste verifica preservação da tabela de referência, isolamento entre empresas, integridade relacional, auditoria, idempotência e concorrência. Os testes HTTP validam identidade direta, propagação de pertença e rejeição de pedidos inválidos. Os testes do gateway usam um downstream local simulado.
