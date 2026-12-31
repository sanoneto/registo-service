# Coach local 3.8 · preparação DEV

**Atualização 3.8.1** — consultar [migração V56, ensaio e reversão](phase381.md). A preparação manual local38.sql ficou limitada à versão antiga. Não combinar os dois caminhos.

Base de integração e3f8059 (inclui c7b7c10). Origem funcional 14f80ef. A versão de Training mais recente altera a composição semanal, revisões e progressão. Mantêm-se o serviço de histórico atual e a leitura do diário por titular. O motor de pagamentos, o gerador de prescrições e os fornecedores de IA não são chamados pelo Coach. O ramo não transporta o piloto nem a simulação de IA.

## Configuração isolada

- Ativação apenas no perfil dev, sem prod nem production. Exige COACH_LOCAL_ENABLED=true, TRAINING_PROGRESSION_PREVIEW=true, COACH_LOCAL_UNTIL no futuro em UTC e COACH_LOCAL_PRODUCT igual ao código de produto contratual. Sem produto ou janela válida não há planos elegíveis. Não há produto predefinido. FIT_TEST existe apenas no ensaio.
- A projeção CoachSubscriptions é de leitura. Cruza o titular, o plano aprovado, training_right, training_acquisition, training_effective_access e billing.tb_subscriptions. A subscrição tem de ser ACTIVE, com termo futuro, código exato e associação ao plano. Uma compra, saldo, oferta manual ou período experimental isolados não dão direito ao Coach nesta proposta. Não cria checkout, pagamento ou alterações nos contratos.
- A projeção requer os objetos das versões 46–48 e 53, acesso pessoal V42 do ambiente correspondente, sessões verificadas, observações V8 e revisões V17. Diário V51 e seguintes conforme configuração Nutrition, com permissão própria. A seleção do diário é explícita e o âmbito por omissão é apenas treino.
- local38.sql é preparação manual exclusiva de uma base descartável. Cria o esquema coach_local e três tabelas (prova positiva, decisão versionada e bloqueio). A prova deve vir de um operador autorizado e ter identificador único e prazo. Chave da conta calculada em SHA-256 de COACH_LOCAL/ seguido do UUID canónico. Nunca importar provas ou decisões do simulador. A autorização anterior fica intacta e não substitui consentimento específico para esta finalidade.
- Aviso summary-local-v1 com retenção configurada entre 32 e 90 dias, 35 por omissão. O mecanismo de decisão herdado usa JdbcTemplate e transação com bloqueio. Uma eventual passagem a JPA deve manter revisão, exclusão mútua e revalidação após leitura. A purga horária requer o componente ativo. O histórico de Training e Nutrition não é removido pela purga.

## Validação nova

- Maven offline com -Dtest=CoachLocal38Test test. Quatro cenários de janela, identidade, plano e autorização.
- PostgreSQL 17 descartável coach_runtime, utilizador dev. Em subscriptions38.sql substituir QUERY38 pelo texto SQL de CoachSubscriptions, substituindo :owner por account e :product por product_code. Executar com ON_ERROR_STOP. Todas as linhas sintéticas são revertidas. Valida ativo, código divergente, outro titular, cancelamento, expiração e termo desconhecido. Não é uma subscrição comercial.
- Os testes da projeção SQL, do controlador e da interface são separados. Não equivalem a um percurso integrado do novo produto.

## Condições e reversão

Antes de qualquer lançamento, confirmar produto, origem verificável de maioridade e base jurídica, definir migração versionada e privilégios mínimos (preferir uma vista de direitos sem leitura direta de billing), validar o percurso integral e a retirada do consentimento após perda total do módulo Training. O guard do módulo pode impedir a chegada ao endpoint nesse caso. Garantir limpeza independente quando o componente estiver desligado e rever a janela de revalidação de acesso do cliente. Manter a proteção de ambiente até autorização explícita.

Reversão em DEV por desativação do atalho e do endpoint, retornando a 8336e727 no frontend e e3f8059 no serviço. Não apagar provas ou decisões fora do ciclo de retenção. Manter o processo de expurgo autorizado. Não reverter as migrações de Training ou Nutrition. Sem Flyway novo em produção.
