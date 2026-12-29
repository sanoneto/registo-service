# Coach 3.3.2 — validação Windows DEV

Bases f6cd5f75 e 2be02343. PostgreSQL 17 descartável, aplicação dev,
Chrome com login DEV real e duas contas de laboratório. Sem fornecedor externo.
Aplicar dev/coach/setup.sql apenas numa base isolada com o esquema da aplicação
compatível. A cópia inicial precisou das vistas de acesso, dos campos do catálogo
e de retirado_em. Foram usados dois planos sintéticos aprovados de titulares
diferentes, com direitos manuais locais. Não alterar direitos no ambiente partilhado.

## Evidências

- Antes de iniciar o serviço, inserir marcadores distintos de retenção. Com
  35 dias de retenção, a execução automática no arranque eliminou a decisão e
  o pedido com 36 dias e a prova vencida. Conservou a decisão com 34 dias e a
  prova válida. Não foi chamado purge manualmente nem se aguardou o segundo ciclo.
- A conta A teve resposta LOCAL antes da autorização, SIMULATED após aceitar e
  LOCAL após retirar. Uma revisão desatualizada obteve 409. A decisão persistiu
  entre logins. Registo final sem contar o marcador: uma autorização, uma
  retirada e um único pedido DONE.
- A conta B, Premium sem prova de maioridade, não pôde autorizar (409) nem
  consultar o plano A (403). As consultas próprias ficaram locais. Verificação
  por API na sessão Chrome porque a conta B entrou em Training sem atalho visível.
- Expirar a prova de A e voltar a entrar confirmou o aviso de maioridade,
  a ausência dos botões de autorização e resumo e o acesso ao Coach local.
  O teste representa um menor pela ausência de prova positiva. Não verifica
  idade documental nem usa dados de menores.
- Não houve alterações funcionais. Manuais de utilização e administração
  permanecem iguais. Sem chamadas de IA, cobrança, merge ou deployment.
