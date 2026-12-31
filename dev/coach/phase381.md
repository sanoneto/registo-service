# Coach 3.8.1 · ensaio DEV isolado

Bases 8b71d7c e c49a118f. Dados sintéticos em PostgreSQL 17 separado. O ensaio usou duas sessões autenticadas de laboratório, com registos de sessão temporários na cópia de teste. Os gateways encaminharam Training e Nutrition para os serviços isolados. Usámos duas instâncias do mesmo artefacto com o Coach ligado e desligado. Nenhuma escrita em sistemas comerciais.

## Migração e recuperação

1. Confirmar a instância descartável, a ausência de V56 concorrente e de um esquema coach_local prévio. Nunca executar local38.sql antes da V56. Se existir o esquema manual, interromper e reconciliar os dados e privilégios separadamente. Não apagar nem importar consentimentos do simulador.
2. Guardar um dump consistente antes da alteração e registar a impressão dos dados de negócio. O ensaio usou pg_dump -Fc. Os registos de autenticação ficam excluídos dos restauros. Bloquear escritas durante o ensaio de recuperação.
3. Aplicar V56__coach_local_privacy.sql pelo Flyway. O laboratório tinha o esquema materializado, sem histórico de migrações preenchido. Usámos Flyway 11.7.2, histórico separado registos.coach381_history, baseline 55, localização com apenas V56, migrate e validate. Esta baseline serve exclusivamente para esta cópia. Não substitui a validação da cadeia completa do ambiente de destino.
4. A V56 restringe o esquema, separa as provas positivas e as decisões e reserva o bloqueio transacional. Não cria permissões de subscrição. Testar com a identidade de serviço do destino antes de qualquer promoção. O laboratório utilizou o proprietário da base. A rotina de limpeza depende do componente ativo.
5. Para reverter a aplicação, desativar a interface e o serviço preservando o esquema e o tratamento de revogações. Para reverter a base no laboratório, restaurar a cópia anterior numa base nova, validar integridade antes de trocar a ligação e conservar a versão mais recente. Nunca repor um consentimento revogado ou eliminar escritas posteriores. Se houver alterações concorrentes, manter o esquema e reconciliar antes de qualquer troca.
6. Ensaio realizado em dois destinos separados com pg_restore --exit-on-error. A cópia anterior ficou sem coach_local. A posterior recuperou V56, as três decisões incluindo a retirada e passou novamente em validate. Os dados de planos, prescrições, 12 sessões, 12 refeições, 14 registos de água e duas revisões mantiveram a mesma impressão agregada em ambas. Os dumps locais são temporários e não se destinam a produção.

## Resultados

- Produto FIT_TEST, duas subscrições sintéticas. Conta A com 42,9% de presença, 83,3% de correspondência e 7 L. Conta B com 14,3%, 50% e 14 L. O diário só aparece após escolha.
- Primeira leitura de histórico após expiração, cancelamento e perda da associação ao direito devolveu 403 em todos os casos. Remoção do painel em 202, 798 e 209 ms, respetivamente. Medição local após a atualização, sem garantia de latência máxima. Revalidação a cada segundo após a resposta anterior enquanto aberto. Considerar o custo das consultas antes de escalar.
- Ao reativar, as duas contas recuperaram o histórico sem ativar o diário automaticamente. Após perda total do módulo, a conta B retirou a autorização no perfil. O endpoint DELETE exige identidade e sessão coincidentes. A reativação recuperou o direito, mas o histórico continuou bloqueado por falta de consentimento.
- Coach desligado devolveu 404 para acesso e histórico, Training manteve 200 na versão do plano das duas contas. O modo desligado não oferece o endpoint de retirada. Antes do lançamento é preciso garantir um canal independente de exercício de direitos e expurgo.
- Testes novos CoachWithdrawal381Test e tests/coach381.mjs. Sem chamadas de IA ou de pagamento. Sem autorização de produção.
