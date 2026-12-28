# Nutrition — ligação ao Billing

Base do Registo 197dfef, com histórico Flyway até V54 em produção. Não há migrações nesta publicação. Aplicar também docs/deployment.md do projeto. NUTRITION_DIARY_BILLING_ENABLED fica desligada por omissão. Ativar apenas após confirmar o recurso Billing, os pins e a ligação HTTP privada autorizada a billing-service na porta TCP 8084. Não alterar o endereço de outros clientes Billing nem criar um caminho alternativo. Exigir o mesmo titular nos dois serviços, sem expansão do piloto.

O pedido usa o bearer verificado da sessão existente, sem seguir redirecionamentos e sem incluir fotografia, refeições ou histórico. A consulta do plano aceita apenas limites coincidentes, Checkout desligado e custo cobrado zero. Se o Billing estiver indisponível, o piloto previamente autorizado mantém os limites locais. A autorização do diário, o consentimento e o controlo local de utilização permanecem obrigatórios. Não se alteram os procedimentos apresentados no manual de utilizador nem os PDFs públicos.

Exclusivamente em nutrition-sandbox, sem prod nem production, a integração reserva no Billing pela chave de idempotência original e recusa duplicados e indisponibilidade. Não misturar o perfil sintético com a produção. Não ativar a modalidade paga. Uma falha após reserva remota exige reconciliação antes de atribuir novo crédito.

Reverter para a imagem anterior se necessário, conservando a base e as permissões anteriores. Verificar a sessão do piloto, a saúde dos serviços e o histórico de migrações.
