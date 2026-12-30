# Coach DEV 3.4.4 — isolamento do piloto

Substitui o cenário de 1 € da fase 3.4.3. Autorização real de 0 €.
Projeto gratuito separado, sem faturação associada. Chave limitada à Gemini API,
sem instalação local. Só aplicar lista de IPs após validar a saída pública
estável do servidor DEV. Nunca usar credenciais ou fundos de Nutrition.

Um piloto corresponde a um UUID estável. Reutilizar o mesmo UUID após reinício.
O bloqueio da linha de orçamento serializa reservas. Contam todas as linhas,
incluindo HELD e UNKNOWN. Ambas impedem novos envios. Nunca limpar o histórico
nem criar outro UUID para retomar o piloto. Sem migração adicional.
POST com corpo de utilização única, sem redirecionamentos ou reenvio automático.

## Provisão para dez pedidos de texto

[Preços standard](https://ai.google.dev/gemini-api/docs/pricing#gemini-3.1-flash-lite)
em USD por milhão de tokens. Entrada 0,25 e saída 1,50 incluindo
[raciocínio](https://ai.google.dev/gemini-api/docs/thinking). Um candidato,
nível MINIMAL, sem ferramentas. Para recibos aceites, por pedido, até 2 000
tokens de entrada e 256 de saída total incluindo raciocínio.

10 × (2 000 × 0,25 + 256 × 1,50) / 1 000 000 = 0,00884 USD.
Com hipótese prudencial de 2 EUR/USD incluindo câmbio, impostos e margem,
0,01768 €. Reserva de 10 × 2 500 µ€ = 0,025 €, com folga de 0,00732 €.

O limite prévio de 768 bytes incide sobre o JSON com dados sintéticos fixos.
Bytes não demonstram a contagem faturável do fornecedor. O total de tokens
é conferido após a resposta. Excesso ou falha bloqueia o piloto e mantém a
reserva integral. A provisão não garante o valor de uma fatura. Manter
desativado até comprovar os limites faturáveis e obter autorização expressa.

Manuais revistos quanto ao âmbito. Sem alteração de interface, acesso ou
percurso do utilizador. Mantêm-se os manuais e PDF existentes.
