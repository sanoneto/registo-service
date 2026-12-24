# Direitos comerciais de treino em DEV

A V47 complementa a V46. Uma compra avulsa paga ou uma subscrição ativa permite um plano. Eventos repetidos e renovações da mesma subscrição não acrescentam direitos. Concessões do Billing mantêm o plano indicado. Só se admite um pedido pendente até à aprovação. Histórico sem limite comercial.

## Administração

Com sessão de administração, usar PUT `/api/v1/training/rights/{uuidCliente}/limits` com o corpo completo `{"maxActive":null,"maxMonthly":null,"regenerations":2}`. Os dois primeiros campos limitam planos ativos e admissões mensais. O valor nulo desativa apenas o teto suplementar. Não concede aquisições. O terceiro aceita 0 a 100 regenerações e aplica-se às próximas vinculações, sem reduzir saldos atribuídos.

## Utilização

GET `/api/v1/training/rights` devolve o saldo próprio. Enviar um UUID em `Idempotency-Key` nos pedidos comerciais POST `/api/v1/training/plan`. Reutilizar a chave e o corpo original ao repetir um pedido sem confirmação. Para regenerar, indicar o mesmo `id` e uma nova chave. Cada geração automática concluída debita uma unidade. A preparação manual e a revisão não debitam gerações. A versão anterior é arquivada e a nova exige revisão e aprovação.

## Reversão

Guardar backup PostgreSQL de acesso restrito, confirmar SHA-256 e restaurar numa base isolada. Comparar planos, conteúdos, aprovações, sessões e evolução. Validar o histórico Flyway e permissões sobre as novas tabelas e vistas. Em reversão, suspender escritas, preservar o estado atual e reconciliar operações posteriores ao backup antes de promover a cópia restaurada. Nunca apagar o histórico Flyway.
