# ProAct Coach 3.6 · histórico local em DEV

Consulta de leitura no backend. Sem modelo externo, contadores, alteração de prescrições ou envio de mensagens. A interface de cliente continua fora desta fase.

## Acesso

GET /api/v1/training/coach/history/{planId} com sessão Bearer. Perfil dev, sem prod ou production, coach.sim.enabled e training.progression.preview ativos e janela coach.sim.until válida. Aplicam-se os direitos de Training, a lista Premium, a prova de maioridade e a autorização ativa do resumo Coach. A revisão do consentimento é verificada novamente antes de devolver os resultados. A conta resulta exclusivamente da sessão. O plano tem de estar associado, aprovado por outro interveniente, disponível para execução e pertencer à conta.

Enviar X-Coach-History-Scope igual a TRAINING ou TRAINING_AND_DIARY. A segunda opção requer também nutrition.diary.enabled, acesso do titular ao diário e aceitação ativa quando está em vigor o piloto Nutrition. Não selecionar o diário sem opção expressa da pessoa. Sem permissão, a consulta combinada é recusada. O âmbito TRAINING não lê o diário. Para obter apenas uma proposta de texto usar draft=TRAINER ou draft=NUTRITIONIST, este último apenas no âmbito combinado. O valor por omissão é NONE. Não existe envio automático.

## Interpretação

- weekly contém o resumo dos últimos sete dias completos em Europe/Lisbon. comparisons contém 7 contra 7, 14 contra 14 e 28 contra 28 dias anteriores, excluindo o dia em curso. Datas inicial e final inclusivas na resposta.
- TrainingHistoryService fornece até 100 sessões estruturadas do plano. Ao atingir o limite, o resumo avisa e suprime deltas de treino e assiduidade. Não se incluem rascunhos em curso. Frequência conta dias com pelo menos uma série concluída. A assiduidade mede presença nesses dias quando previstos no calendário, não conclusão da dose nem ausência efetiva. Não é calculada com calendário desconhecido, janela parcial do plano ou revisões diferentes.
- Os deltas comparam período atual menos anterior. Cargas máximas, séries e repetições usam apenas séries concluídas e distinguem ID e revisão do exercício. Uma carga superior não comprova aumento de força. Repetições incompletas não produzem totais presumidos.
- O diário pertence à conta. A correspondência alimentar é uma aproximação estrita à adesão. Exige um único plano ativo, revisão publicada válida nesse dia, designação inequívoca e igualdade dos identificadores FDC e das porções em gramas. Alimentos equivalentes não são inferidos. O dia de mudança da prescrição não é comparado. A taxa usa apenas refeições comparáveis. Ausência de prescrição comparável não significa zero adesão. A água é a soma registada, sem meta presumida. O delta de água exige registos em todos os dias de ambos os períodos.
- Sem dados suficientes usar null ou “sem dados”. Não inferir faltas, motivos ou resultados clínicos. As respostas não incluem notas livres, identidade, alimentos individuais ou dados clínicos.

## Validação

CoachHistory36Test e CoachHistory36HttpTest cobrem o motor e o contrato HTTP com autenticação sintética. CoachHistory36PostgresIT e CoachDiary36PostgresIT usam uma base PostgreSQL isolada coach_test, com repositórios reais e permissões simuladas. Os testes não requerem o ambiente partilhado. Sem migrações novas. A revisão dos manuais não identificou alterações aos percursos atuais de utilizadores ou administração. A interface será tratada na fase 3.7.
