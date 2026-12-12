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

O backend valida preço, tipo e aulas do pack e calcula o saldo pela soma de aulas usadas dentro da transacção. Os lançamentos ao mesmo sócio são serializados por PostgreSQL. Repetir uma sessão no mesmo dia e hora ou o mesmo pack no mesmo dia devolve HTTP 409. Este último critério exige confirmação funcional se existirem compras legítimas repetidas do mesmo pack num dia. O comprovativo segue para o e-mail da conta activa inequívoca. O envio automático só é iniciado após o commit e com permissão de comprovativo.

O painel do frontend ainda calcula o saldo visual pela quantidade de registos. Quando um registo antigo representa mais de uma aula, o valor mostrado pode divergir do saldo imposto pelo backend.

Ordem de integração proposta após nova aprovação: gateway seguido do backend. Antes de disponibilizar o percurso, conceder e validar as delegações de forma controlada. Para rollback, manter as tabelas aditivas e a verificação de Bearer. Não restaurar a confiança em cabeçalhos nem reabrir operações financeiras por papel genérico.
