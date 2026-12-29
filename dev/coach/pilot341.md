# Coach 3.4.1 · apenas DEV sintético

Atualização posterior em [3.4.2](pilot342.md).

Autorização real de 0 €. Não provisionar chaves. A classe CoachPilotHttps
recusa o envio antes de ler o segredo ou criar o cliente. Sem endpoint público,
bean de produção ou flag de ativação. O Coach dos utilizadores continua local
ou simulado, sem ligação ao piloto. Não usar o contador em memória da fase 3.4
para autorizar pedidos.

## Registo e paragem

Aplicar pilot341.sql exclusivamente numa base DEV descartável. Sem migração
automática ou financiamento inicial. Para ensaios, CoachPilotRun.simulate
recebe um identificador de pedido, um cenário fixo e um simulador. Usar o
mesmo UUID de piloto em todos os processos e reinícios. O esquema coach_pilot
não usa saldos de Training, Nutrition ou billing. Guarda apenas UUID, cenário,
montantes, estado e instantes. Não contém conversas ou identificadores de cliente.

O limite acumulado por piloto varia entre 0 e 1 000 000 microeuros fictícios.
A linha do piloto serializa reservas. Só é admitida uma pendência por piloto.
Uma chave repetida não gera novo pedido. A reserva de 2 500 microeuros usa
os máximos de 2 000/500 tokens e o fator prudencial da fase 3.4. A confirmação
liquida o custo calculado. Falha incerta bloqueia e conserva o máximo.
Um HELD após interrupção também impede novo envio. Exigir revisão manual com
prova do custo antes de regularizar. Nunca libertar por simples timeout.

Paragem imediata no processo através de CoachPilotRun.stop(), com cancelamento
da tarefa e bloqueio persistente. Para parar através de uma sessão administrativa
autorizada na base isolada, usar a instrução parametrizada seguinte e confirmar
o commit. Não disponibilizar esta operação ao navegador.

    UPDATE coach_pilot.budget SET stopped=true WHERE pilot=:pilot RETURNING stopped;

As outras instâncias verificam a paragem antes do envio, durante a espera
(intervalos de 100 ms mais latência da base) e antes de aceitar o resultado.
Não há garantia de anulação de um pedido já recebido por terceiros.

## Condições pendentes

- Sem GO para rede. Antes de qualquer piloto, exigir aprovação de prazo e
  montante, preço e câmbio atualizados, impostos e custos máximos verificáveis.
  O teto protege o registo simulado e não constitui garantia sobre uma fatura
  real. Vincular qualquer envio futuro exclusivamente à reserva persistente.
  Separar permissões de provisionamento, operação e reconciliação.
- O transporte preparado usa HTTPS com destino fixo, validação TLS padrão,
  sem redirecionamentos, timeout e resposta JSON limitada. Uma eventual chave
  exclusiva deverá ser montada no servidor em /run/secrets/coach_pilot_gemini
  com leitura limitada ao processo, restrições no fornecedor e rotação. Não
  registar cabeçalhos, corpos nem exceções do fornecedor. Não utilizar chaves
  de Nutrition. Confirmar cancelamento e limites de leitura antes de ligar a rede.
- Confirmar elegibilidade do serviço pago no EEE, processamento e retenção
  Google de 55 dias para controlo de abusos, contrato, regiões, subcontratantes
  e transferências. Privar menores de acesso ao cliente Gemini e excluir uso
  clínico. Antes de admitir dados pessoais exigir fundamento, avaliação de
  impacto quando aplicável, transparência, retirada, prazos e controlo de direitos.
  As autorizações DEV não permitem qualquer transferência.

[Termos Gemini](https://ai.google.dev/gemini-api/terms) · [Retenção](https://ai.google.dev/gemini-api/docs/usage-policies) · [CNPD](https://www.cnpd.pt/organizacoes/outras-obrigacoes/avaliacao-de-impacto/)
