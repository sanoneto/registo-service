# Coach AI 3.4.3 · ensaio DEV Windows

**GO para a simulação. NO-GO para a API real e produção.** Autorização e
despesa efetiva de 0 €. Não se ligou o piloto a contas, aplicações ou segredos reais.

## Evidência e reprodução

Em PostgreSQL 17 descartável e vazio, usar as variáveis COACH_TEST_DB e
COACH_TEST_PASSWORD descritas em phase3.md e o JDK 21. Executar apenas
`mvnw.cmd -o -Dtest=CoachPilot343IT package`. O ensaio prepara pilot341.sql
e pilot343.sql por ordem. O segundo amplia a lista fechada de casos sem
alterar montantes, linhas anteriores ou esquemas de outros módulos.
Não aplicar ao DEV partilhado. Não existem migrações automáticas.

Oito testes novos passaram e o pacote Maven foi construído. Servidor local
em 127.0.0.1 com porta efémera, certificados emitidos por CA temporária do
ensaio, sem instalação no Windows. O cliente negociou TLS 1.3. Com CA não
reconhecida, certificado expirado ou SAN incorreto, o servidor recebeu zero
pedidos HTTP. O redirecionamento 307 não foi seguido e uma resposta de
65 537 bytes foi recusada. O teste ainda verificou o bloqueio de destino
externo na via local e a limpeza do buffer de um segredo excessivamente longo.

## Dez consultas sintéticas fixas

O pedido JSON pede os índices de base zero dos exercícios indicados, na
ordem original e sem eliminar repetições. A lista seguinte é construída
em CoachGeminiPilot.Fixture. Não inclui mensagens abertas nem dados derivados
de clientes. A resposta só é aceite quando coincide com a sequência 0 até n−1.

|Caso|Conteúdo|n|
|---|---|---:|
|SINGLE|Mobilidade|1|
|PAIR|Aquecimento e caminhada|2|
|SHORT|Remada, flexão e prancha|3|
|LEGS|Agachamento, passada, ponte e gémeos|4|
|REPEATS|Marcha alternada com corrida, incluindo repetições|5|
|CORE|Respiração, ponte, dois tipos de prancha, extensão e rotação|6|
|CIRCUIT|Circuito com marcha repetida e retorno à calma|7|
|SIDES|Movimentos à esquerda e direita, ponte e pausa|8|
|INTERVALS|Aquecimento, blocos A/B numerados e recuperação|9|
|FULL|Sessão completa do aquecimento ao alongamento|10|

Estes casos representam a tarefa permitida de seleção e ordenação, não
medem a qualidade de aconselhamento ou a utilidade de respostas livres.

## Circuito financeiro

1. A entrada real rejeita autorização inferior a uma reserva antes de abrir o
   ficheiro de credenciais. O simulador aceita apenas um cenário fixo.
2. PostgreSQL bloqueia a linha do piloto e soma custos e reservas anteriores.
   O limite efetivo é o menor entre o teto persistido e o autorizado. A chave
   piloto/pedido é única. Só uma reserva em aberto é permitida por piloto.
3. Uma permissão de uso único verifica a reserva, prazo e interrupção antes
   do envio. A execução tem limite de cinco segundos. Não há repetição aplicacional.
4. O fornecedor de teste responde com contagens simuladas. O custo é arredondado
   para cima em micro-USD e multiplicado por dois para a reserva prudencial em
   micro-EUR. A diferença entre o total e a entrada inclui raciocínio. Falhas
   incertas conservam a reserva e param o piloto. Uma interrupção antes da
   reconciliação deixa HELD e impede novas reservas até revisão.
5. Na prova de fronteira, 399 registos de teste de 2 500 micro-EUR totalizaram
   997 500. Uma resposta HTTPS de 2 000/500 tokens completou 1 000 000.
   O pedido seguinte não chegou ao servidor. O teto aplica-se a um UUID,
   não ao projeto Google, a vários pilotos ou a despesas fora deste circuito.

|Dez pedidos de texto|Entrada/saída por pedido|Custo API estimado|Contabilidade simulada|
|---|---|---:|---:|
|Cenário base|150/30|US$ 0,000825|0,001660 €|
|Máximo modelado|2 000/500|US$ 0,0125|0,025000 €|

Hipóteses do [preçário Gemini](https://ai.google.dev/gemini-api/docs/pricing)
para Gemini 3.1 Flash-Lite standard, US$ 0,25 e US$ 1,50 por milhão de
tokens de entrada e saída. As contagens são programadas no simulador.
O fator dois não é uma cotação de câmbio. Não foram medidos tokens Google.
Antes de qualquer GO, confirmar modelo, preço, impostos, câmbio e custos
mínimos de faturação. Proibir ferramentas e funcionalidades pagas adicionais.
O teto de 1 € é demonstrável no registo, sem garantia absoluta de fatura
externa. Um custo superior ao previsto pode ser identificado só após o envio.
Restringir provisionamento a um piloto, impedir edição direta do registo,
limitar a execução aos dez pedidos aprovados e reconciliar com a faturação.

## Reutilização e credenciais

NutritionGemini e CoachPilotHttps usam o mesmo modelo, generateContent,
POST JSON, cabeçalho x-goog-api-key e contagens de usageMetadata. O Coach
reutiliza CoachPremium.cost e CoachSimulation.indices. O cliente Nutrition
é específico de fotografias e tem timeout diferente. Não foram partilhados
cliente HTTP, chave, quotas ou tabelas comerciais. Training não foi alterado.

A chave real não foi lida nem validada. A integração prevê segredo montado,
sem links simbólicos, cabeçalho em vez de URL, TLS com validação padrão e
sem proxy ou redirecionamentos. O buffer é limpo, mas o cabeçalho Java usa
String e não permite garantir apagamento imediato da memória. Proibir
registos HTTP detalhados, dumps e partilha de credenciais. Antes de ativar,
validar segredo dedicado de servidor, restrição de API e origem, permissões
de leitura, rotação e revogação. [Guia de chaves Google](https://ai.google.dev/gemini-api/docs/api-key).

## Requisitos para um eventual piloto sintético

- Portugal consta nas [regiões disponíveis](https://ai.google.dev/gemini-api/docs/available-regions).
  Os [termos Gemini](https://ai.google.dev/gemini-api/terms) exigem operador
  adulto, finalidade profissional, sem cliente dirigido a menores ou suscetível
  de utilização por menores e sem utilização clínica. Para disponibilização
  de clientes API no EEE são exigidos serviços pagos. Confirmar a modalidade
  aplicável ao ensaio interno e a aceitação pela entidade competente.
- Entradas inteiramente fictícias sem referência a pessoas identificáveis
  não são dados pessoais. O [considerando 26 do RGPD](https://eur-lex.europa.eu/eli/reg/2016/679/oj/eng)
  não exclui contas de operadores, IPs, telemetria ou outros metadados
  identificáveis. Rever finalidade, base, informação, acesso e retenção desses
  dados. Não usar dados pseudonimizados ou consentimentos da simulação como
  autorização para transmitir informação de clientes.
- Rever contrato de tratamento e transferências com a entidade responsável.
  Nos serviços pagos a Google distingue treino de produto de monitorização
  de abusos. A [política de utilização](https://ai.google.dev/gemini-api/docs/usage-policies)
  prevê retenção de 55 dias para pedidos, contexto e respostas. Não assumir
  residência exclusiva na UE ou retenção zero.
- Não há conversa com utilizadores finais neste ensaio técnico. Antes de
  disponibilizar um assistente a pessoas, rever [transparência no Regulamento
  da IA](https://digital-strategy.ec.europa.eu/en/faqs/transparency-obligations-under-article-50-ai-act),
  formação dos operadores, direitos e necessidade de avaliação de impacto.
  A análise documental não confirma contratos assinados ou aprovação jurídica.

O guia DEV é a evidência desta fase. Não se alteraram a interface, as
permissões administrativas, as capturas ou os PDF publicados.
