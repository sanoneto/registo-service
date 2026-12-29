# Coach 3.4.2 · transporte e reserva

Para as dez consultas e o ensaio de certificados consultar [3.4.3](pilot343.md).

O ponto de entrada CoachPilotRun.gemini recusa o pedido com a autorização
real de 0 €, mesmo que exista saldo simulado. Não há endpoint público, chave
configurada, autorização por variável de ambiente ou chamada externa.

A via preparada limita a reserva ao menor valor entre autorização e teto
persistente. O executor emite uma permissão de uso único dentro da tarefa
reservada. Antes do envio, a permissão exige a mesma reserva HELD, cenário,
piloto, pedido, montante, prazo e ausência de paragem. A confirmação reconcilia
o custo. Falha incerta conserva a reserva e bloqueia o piloto. O simulador
HTTPS usa o mesmo executor e constrói o pedido com uma chave fictícia.
Os dados de Training e Nutrition não entram no piloto.

Validação nova em PostgreSQL 17 descartável com CoachPilot342IT. Bloqueio
real mesmo com saldo simulado, reconciliação e corte, concorrência e repetição,
falha conservadora e paragem entre instâncias. Não houve ensaio TLS externo.

## NO-GO para rede

- Obter nova autorização explícita com prazo, piloto único e verba. O teto
  técnico de 1 € não é autorização de despesa. Fixar preços, impostos e câmbio
  e confirmar o custo máximo do fornecedor antes de reservar.
- Manter os cenários sintéticos separados de utilizadores. Aprovar projeto,
  credencial restrita, rotação e permissões mínimas na base. Validar transporte,
  limites do corpo, expiração, redirecionamentos e cancelamento com servidor
  TLS de ensaio. Uma paragem não anula custos já aceites pelo fornecedor.
- Validar contrato, território, retenção, transferências e restrições etárias
  e clínicas. Não reutilizar consentimentos DEV para transmissão externa.
  Rever a necessidade de avaliação de impacto antes de admitir dados pessoais.

[Termos Gemini](https://ai.google.dev/gemini-api/terms) · [Tratamento de dados](https://ai.google.dev/gemini-api/docs/usage-policies)
