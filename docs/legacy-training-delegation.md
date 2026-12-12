# Delegação nas operações legadas de personal training

A alteração do PR #78 exigia administração para criar ou editar registos, registar packs e reenviar comprovativos. Também restringia a consulta ao próprio sócio. O fluxo `TrainingLog.tsx` permite a profissionais consultar um pack por número de sócio, criar packs e registar sessões pelo mesmo `save-complex`, e reenviar comprovativos. A tabela de preços é consultada pela mesma interface. A sua alteração exigia protecção explícita para poder servir de referência financeira.

| Operação | Administração activa | Profissional atribuído | Praticante titular | Outro utilizador |
| --- | --- | --- | --- | --- |
| Listar registos | Todos | Com `READ_RECORDS` | Próprios | Sem resultados privados |
| Consultar pack/pagamento | Sim | Com `READ_PAYMENT` | Próprio | Recusado |
| Gravar registo e debitar aulas | Sim | Com `CREATE_RECORD` | Recusado | Recusado |
| Registar pack/pagamento | Sim | Com `CREATE_PAYMENT` | Recusado | Recusado |
| Editar assinatura de registo | Sim | Com `EDIT_RECORD` | Recusado | Recusado |
| Reenviar comprovativo | Sim | Com `RESEND_RECEIPT` | Recusado | Recusado |
| Eliminar registo ou alterar tabela de preços | Sim | Recusado | Recusado | Recusado |

As permissões podem ser revogadas por operação. Um pedido com registos e pagamentos exige ambas as permissões. Uma permissão de registo não implica uma permissão de envio. O papel do JWT tem de corresponder ao papel actual da conta. O serviço de autenticação usado no ensaio emite `ESPECIALISTA` para o percurso profissional. O frontend também reconhece `PERSONAL_TRAINER` e `GINASIO`.

A V10 cria as tabelas de delegação e controlo de escrita sem povoamento automático. Para preparar uma delegação, a equipa autorizada deve confirmar o profissional, o praticante e cada operação com uma fonte identificada e guardar a evidência no processo de concessão. Atribuições de planos clínicos, nomes, assinaturas antigas e endereços de e-mail não bastam para conceder direitos financeiros. Números de sócio ambíguos devem ser reconciliados manualmente. Sem concessão expressa, o percurso profissional permanece fechado.

Um registo legado cujo número de sócio diverge do número no pack associado fica de fora da consulta e do comprovativo. O registo histórico permanece intacto.

O backend valida preço, tipo e aulas do pack e calcula o saldo pela soma de aulas usadas. Os lançamentos ao mesmo sócio são serializados por PostgreSQL. A leitura devolve `saldoAulas` com aulas adquiridas, usadas, disponíveis e estado. Mantém-se a leitura sem pack com 404. Os totais inaplicáveis ou indeterminados são nulos. O comprovativo segue para o e-mail da conta activa inequívoca. O envio automático só é iniciado após o commit e com permissão de comprovativo.

## Compras e decisões comerciais

A selecção existente usa o pack com o ID mais recente para cada sócio. O saldo dos packs anteriores não é transferido. A correcção mantém essa selecção e as regras existentes de utilização e validade. Uma compra pela API com nova chave pode activar um novo pack do mesmo tipo no mesmo dia. O formulário mantém a regra anterior de exposição das compras quando não há pack seleccionado. Antecipar explicitamente uma renovação pelo formulário, acumular aulas ou alterar validade exige aprovação comercial.

A V11 guarda a chave e a impressão do pedido. A reserva, o pagamento, o consumo de aulas no mesmo pedido e o commit pertencem à mesma transacção. A repetição da chave com a mesma identidade e conteúdo devolve o mesmo resultado HTTP e evita novo comprovativo. Com conteúdo diferente devolve 409. Pedidos sem chave de compra devolvem 400. A compra deve seguir pelo frontend compatível aquando da futura activação.

## Inventário e activação das delegações

O serviço de autenticação versionado emite ADMIN, USER, ESTAGIARIO, ESPECIALISTA e GESTOR. O gateway lê os papéis assinados e o backend confirma o papel actual da conta. O frontend reconhece PERSONAL_TRAINER e GINASIO, mas estes dois papéis não constam do emissor em análise. ESPECIALISTA só pode desempenhar operações legadas de personal training quando existe uma delegação explícita para cada operação. Uma atribuição clínica não equivale a uma delegação financeira.

Em ambiente isolado, o inventário contém apenas fixtures. Os números e as identidades de atribuições reais requerem um inventário de leitura autorizado. Para o preparar:

1. Listar as delegações existentes em `GET /api/registros-treino/delegacoes`. A visão administrativa inclui IDs do profissional e do praticante, operação, revogação e elegibilidade actual. Uma linha activa com conta desactivada ou sócio ambíguo é inelegível.
2. Conferir separadamente os vínculos por plano clínico com o registo operacional e os responsáveis. Uma associação com texto livre, conta obsoleta ou números de sócio repetidos é candidata a revisão manual. Preservar todos os vínculos históricos.
3. Registar uma decisão por par e operação com `PUT /api/registros-treino/delegacoes/{profissional}/{praticante}/{operação}`, incluindo `active` e uma referência à evidência. A V11 guarda responsável, data, operação, estado e referência. A concessão de leitura não concede gravação, pagamentos ou reenvio.
4. Antes de activar, comparar a lista confirmada com o inventário de profissionais em operação e ensaiar uma operação legítima por permissão necessária. A V10 é aditiva e pode ser aplicada antes da troca do backend. Provisionar as delegações validadas em ambiente controlado e aprovar a cobertura antes de activar as restrições de tráfego. Manter a versão anterior até concluir esta etapa.

Ordem de integração proposta após nova aprovação: gateway seguido do backend. Antes de disponibilizar o percurso, conceder e validar as delegações de forma controlada. Para rollback, manter as tabelas aditivas e a verificação de Bearer. Não restaurar a confiança em cabeçalhos nem reabrir operações financeiras por papel genérico.
