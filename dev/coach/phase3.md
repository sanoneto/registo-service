# Simulação híbrida DEV

Usar apenas uma base descartável com dev/coach/setup.sql. O registo coach_sim
é exclusivo do Coach, separado de Training e Nutrition. Não reutilizar uma base
de testes entre execuções. Não aplicar em produção.

No perfil dev, coach.sim.enabled exige true. Definir coach.sim.until como instante UTC
de expiração, coach.sim.monthly-micros como teto global fictício (0 por omissão,
máximo 5 000 000) e coach.sim.premium-accounts como lista separada por vírgulas
de SHA-256 hex minúsculo de COACH_SIM/ seguido da identidade autorizada em UTF-8.
Lista vazia por omissão. Não colocar identidades ou hashes no Git.

Só SUMMARY pode reservar. Limites por conta em UTC de 5/dia, 90/mês, um pedido
ativo e 112 500 microdólares simulados/mês. Reserva de 1 250 antes da simulação,
com reconciliação pelo custo sintético arredondado para cima. Entrada até 2 000
unidades e saída até 500. O simulador recebe apenas intenção e quantidade.
Falha incerta preserva a reserva, sem repetição. Um HELD não reconciliado bloqueia
novas simulações da conta até revisão. Não há faturação, chaves ou fornecedor remoto.

Para CoachHybridIT usar COACH_TEST_DB no formato jdbc:postgresql://127.0.0.1:PORTA/coach_test,
utilizador dev e COACH_TEST_PASSWORD numa instância nova de PostgreSQL 17.

## 3.3.1 · Controlos de privacidade DEV

Base isolada e contas sintéticas. Aplicar setup.sql na base descartável antes
de iniciar. Sem Flyway, migração de dados partilhados ou alterações ao Auth.
O acesso Premium e a confirmação de maioridade são independentes. Neste ensaio
o operador de DEV atesta uma conta sintética adulta previamente verificada.
Não há verificação documental nem integração com um registo de idade real.
Não usar idade do perfil de treino, declarações do navegador nem data de nascimento.
Para uma conta menor, desconhecida ou sem confirmação válida, não inserir prova.
Inserção parametrizada pelo operador, nunca por pedido da aplicação:

    INSERT INTO coach_sim.adult(account_key,proof_id,verified_until)
    VALUES (:digest_da_conta,:uuid_aleatorio_novo,:fim_utc_do_ensaio);

Usar o mesmo digest da lista Premium. Limitar a validade ao ensaio e ao prazo
de retenção. Remover a linha para retirar a prova, usar sempre outro UUID ao
revalidar. A conta tem de autorizar novamente. Não guardar documentos ou nomes.
Manter o utilizador SQL da aplicação sem INSERT ou UPDATE em adult.

POST /api/v1/training/coach/privacy requer Bearer verificado e JSON estrito.
STATUS consulta, GRANT exige notice e revision devolvidos pelo servidor, REVOKE
dispensa versão, prova e direito Premium. Cada transição regista código de conta,
instante UTC, decisão, versão e referência aleatória à prova quando aplicável.
Bloqueio transacional serializa decisões e expurgo. A versão inclui o prazo.
Alterar a versão de ambos os lados quando a finalidade ou o aviso mudar.
A revisão é revalidada antes de reservar, no simulador e antes da entrega,
inclusive em replay. Uma revogação não anula trabalho já iniciado. Suprime
o resumo e mantém o resultado local se o plano ainda estiver autorizado.
O simulador recebe apenas SUMMARY e uma contagem de 1 a 10. Não recebe ID,
texto, dados de saúde, sessão, refeições ou o histórico. Os digests persistidos
são pseudónimos correlacionáveis, tratar como dados pessoais.

coach.sim.retention-days tem valor inicial de 35 dias (32–90 para proteger
as quotas mensais UTC). A decisão caduca no limite. Limpeza ao arrancar e a
cada hora com a simulação DEV ativa. Remove decisões e pedidos antigos,
incluindo reservas fictícias pendentes, e provas expiradas. Nunca elimina
históricos de treino ou nutrição. A desativação suspende o agendamento.
Descartar a base isolada ao encerrar o ensaio. Reverter para a versão anterior
apenas com simulação desligada para evitar contornar as decisões.

### Registo preliminar para avaliação de impacto

Finalidade opcional de síntese do treino aprovado para o titular. Limitar
a equipa autorizada, restringir cópias e registos, documentar acesso, retificação,
oposição, retirada e eliminação. Riscos residuais incluem correlação de hashes,
conta partilhada, acesso a backups e resposta já entregue. Perante incidente,
suspender a simulação, preservar evidência mínima e avaliar notificações.
Sem transferência para fornecedor de IA nesta fase. Antes de piloto externo
validar responsável, fundamento, categorias especiais, necessidade e risco
residual da AIPD, método de verificação etária, controlo por organização,
aviso próprio, contrato, subcontratantes, regiões, transferências e garantias,
retenção do fornecedor e eliminação verificável em cópias. Exigir novas
autorizações jurídica, técnica e financeira. Não reutilizar consentimentos DEV.
