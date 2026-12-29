# Coach 3.4 · contrato offline

Estado histórico da fase 3.4. Para os controlos persistentes e o transporte
bloqueado consultar [3.4.1](pilot341.md).

Orçamento real autorizado de 0 €. O limite proposto de 1 € seria cumulativo
para todo o piloto, sujeito a autorização posterior. Não existe chave, transporte
HTTP, endpoint do piloto, flag de ativação ou ligação aos dados do Coach.
O controlador DEV continua com o fornecedor simulado e os controlos de privacidade.

CoachGeminiPilot prepara generateContent para gemini-3.1-flash-lite, com o
formato JSON usado em Nutrition e os índices e tarifa do Coach. Apenas três
contagens sintéticas fixas (1, 3 e 10). O modelo deve devolver os índices em ordem.
Sem perguntas, dados de conta, sessões, planos, fotografias ou informação clínica.
O objetivo é validar o contrato e a contagem, não demonstrar benefício comercial.

O contador atómico é fictício e limitado à instância. Cada pedido reserva
2 500 microeuros simulados para 2 000/500 tokens com fator prudencial de 2
microeuros por microdólar. Custo desconhecido mantém a reserva. Sem repetição.
Não partilha quotas, chaves ou faturação de Training ou Nutrition.

## Condições antes de autorizar qualquer ligação

- Aprovação explícita do prazo, operador e orçamento. Verificar preços, câmbio,
  impostos, limites e consumo total incluindo raciocínio. Criar registo exclusivo
  persistente, transacional, idempotente e comum a todas as instâncias. Impedir
  que reinícios renovem saldo. Bloquear antes de exceder o teto e suspender em
  caso de consumo incerto. Não usar apenas alertas de faturação.
- Projeto e segredo exclusivos, acesso restrito, saída HTTPS limitada ao destino
  aprovado, timeout, limite de leitura, sem redirecionamentos nem repetições.
  Validar a resposta com o serviço real apenas após novo GO. Manter a aplicação
  e os dados de utilizadores fora do piloto.
- Rever contrato de tratamento, regiões, transferências e retenção Google.
  Para clientes no EEE, confirmar modalidade paga elegível, exclusão de menores
  e de utilização clínica. Antes de qualquer tratamento pessoal, avaliar AIPD,
  base legal, informação e consentimento aplicável. A autorização da simulação
  não cobre dados enviados a terceiros.

[API](https://ai.google.dev/api/generate-content) · [Termos](https://ai.google.dev/gemini-api/terms)
· [Retenção](https://ai.google.dev/gemini-api/docs/usage-policies)
· [CNPD](https://www.cnpd.pt/organizacoes/outras-obrigacoes/avaliacao-de-impacto/)
