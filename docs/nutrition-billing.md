# Nutrition — ligação ao Billing

Base do Registo 197dfef, com histórico Flyway até V54 em produção. Não há migrações nesta publicação. Aplicar também docs/deployment.md do projeto. NUTRITION_DIARY_BILLING_ENABLED fica desligada por omissão. Ativar apenas após confirmar o recurso Billing, os pins e a ligação HTTP privada autorizada a billing-service na porta TCP 8084. Não alterar o endereço de outros clientes Billing nem criar um caminho alternativo. Exigir o mesmo titular nos dois serviços, sem expansão do piloto.

O pedido usa o bearer verificado da sessão existente, sem seguir redirecionamentos e sem incluir fotografia, refeições ou histórico. A consulta do plano aceita apenas limites coincidentes, Checkout desligado e custo cobrado zero. Se o Billing estiver indisponível, o piloto previamente autorizado mantém os limites locais. A autorização do diário, o consentimento e o controlo local de utilização permanecem obrigatórios. Não se alteram os procedimentos apresentados no manual de utilizador nem os PDFs públicos.

Exclusivamente em nutrition-sandbox, sem prod nem production, a integração reserva no Billing pela chave de idempotência original e recusa duplicados e indisponibilidade. Não misturar o perfil sintético com a produção. Não ativar a modalidade paga. Uma falha após reserva remota exige reconciliação antes de atribuir novo crédito.

Reverter para a imagem anterior se necessário, conservando a base e as permissões anteriores. Verificar a sessão do piloto, a saúde dos serviços e o histórico de migrações.

## Candidata comercial desativada

Revisão do manual interno. Mantêm-se o PDF e o manual público do piloto enquanto não houver ativação. Sem alterações aos acessos administrativos.

O perfil comercial exige nutrition.diary.enabled, billing-enabled e pilot-expanded no grupo nutrition.diary, com o piloto ADMIN e até 20 adultos explicitamente verificados. Configurar nutrition.commercial.enabled apenas após aprovação. No mesmo grupo comercial definir service-key e approved-notice iguais aos do Billing, gemini-key dedicada, input-eur-million e output-eur-million como limites superiores em euros com impostos e margem cambial e valid-until UTC em ISO-8601. O prazo tem de cobrir a execução. Suspender se mudarem as condições. Sem chamadas diretas paralelas ou recargas automáticas.

POST /api/v1/training/diary/plus/analyses recebe JPEG até 4 MiB, bearer, Idempotency-Key UUID e X-Nutrition-Consent com a versão aceite explicitamente para a fotografia. Não reenviar automaticamente. O servidor retira metadados e limita a 768 px. Só transmite imagem tratada e catálogo ao Gemini. A resposta é transitória e incerta. Mostrar alimento e gramas para revisão. Gravar por /meals apenas após confirmação manual. Sem confirmação, descartar. O piloto mantém /analyses simulado.

Antes da abertura validar cabeçalhos no gateway e o percurso cliente, incluindo recusa e confirmação. Reconciliar a utilização com Billing conforme docs/nutrition-commercial.md desse serviço. Bloquear novas análises antes de reverter. Preservar tabelas, pins, histórico e cancelamento.
