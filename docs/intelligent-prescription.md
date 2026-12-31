# Motor inteligente de prescrição da ProAct

## Revisão de complementos de força em DEV

Ao gerar ou guardar uma edição, consulte no resumo a duração principal semanal face à meta, o tempo total das seis fases e a diferença em horas, minutos e segundos. A diferença refere-se exclusivamente à fase principal. Por exemplo, no ensaio de cinco dias, 2h12min38s de trabalho principal e 4h05min16s no total deixam 4h02min22s por cumprir face à meta principal de 6h15. A distribuição das pausas respeita o protocolo e a última série de cada sessão não recebe uma pausa fictícia. A revisão não altera os passos de utilização nem os controlos de acesso.

Nos pedidos com duração principal, compare os minutos pedidos com o tempo calculado de cada dia. O limite semanal indicado para hipertrofia é uma estimativa otimista com os exercícios elegíveis. Ignora algumas restrições adicionais, como o esforço indireto. Não é uma dose recomendada.

Quando sobra tempo, o resumo pode sugerir um único exercício de força para revisão profissional. A proposta identifica dia, exercício, séries, repetições, intensidade, cadência, pausa e acréscimo estimado. Não integra a prescrição nem os tempos apresentados. Antes de aprovar, o especialista deve confirmar a adequação ao cliente, editar o dia e revalidar a semana. A edição substitui o resumo anterior.

Sem opção elegível, reveja a duração e os grupos por dia. Não use o cardio, o aquecimento ou o retorno à calma para completar artificialmente o bloco principal. Os planos existentes permanecem inalterados. A revisão mantém as capturas e o PDF do módulo porque utiliza o resumo e a revisão já documentados, sem novos controlos ou alterações às permissões.

## Activação e compatibilidade

O motor está disponível para pré-visualização com o perfil Spring **dev** ou **test** e com training.prescription.preview=true. Os perfis **prod** e **production** excluem o controlador, mesmo que a opção esteja ligada. Os dois métodos exigem identidade Bearer de especialista.

- POST /api/v1/planos/prescricao-inteligente/preview calcula e valida um plano novo.
- POST /api/v1/planos/prescricao-inteligente/validate valida o contexto e uma alteração tipada usando a mesma política.

Ambos são operações de leitura e cálculo. Não criam, aprovam ou executam planos. O modelo tipado não altera os planos anteriores. O percurso legado e a câmara ficam fora desta alteração. Não há migrações nem alterações aos 453 exercícios. O trabalho anterior de verificação profissional do catálogo continua a ser necessário. As [cinco tarefas de segurança](training-production-security-backlog.md) permanecem abertas.

## Arquitetura e regras

| Componente | Responsabilidade |
|---|---|
| ExerciseEligibilityFilter | Lê apenas o catálogo oficial e verifica estado VERIFIED, fase, experiência, dificuldade, capacidade, equipamento e restrições. Ausência de evidência necessária exclui a ficha. Um registo explícito de intolerância recente exclui o exercício. A idade não entra no filtro. |
| ExerciseRanker | Calcula factores explicáveis depois da elegibilidade. Desempata pelo ID estável. Uma preferência ou bom histórico não compensa uma restrição. |
| WeeklyPrescriptionPlanner | Testa subconjuntos de dias dentro da frequência de protocolo e do tecto associado à recuperação. Escolhe blocos por ordem de pontuação, intercalando os dias e verificando cada inserção. Pode repetir um exercício em dias diferentes se houver margem. Não atribui um tipo pré-definido de divisão. |
| SessionDurationCalculator | Soma actividade, pausas, preparação e retorno à calma, transições entre blocos, exercícios e lados. Nas superséries, contabiliza as voltas e as pausas separadamente. |
| MuscleVolumeCalculator | Conta séries directas e indirectas por músculo e finalidade, e reporta os dias de estímulo directo e indirecto. A série unilateral executada nos dois lados é contabilizada uma vez para o mesmo músculo. |
| PrescriptionValidator | Revalida identidade e revisão de catálogo, doses e combinações OPT, tempo, volume, frequência, recuperação, equipamento e restrições. Confirma os padrões pedidos e impede duplicados de trabalho na mesma sessão. |
| PrescriptionOrchestrator | Obriga à triagem e à validação final. Devolve códigos de inelegibilidade ou insuficiência e disponibiliza a demonstração apenas quando passa. A IA fica fora do percurso. |

As ponderações experimentais iniciais são 25% objectivo, 20% fase OPT, 20% equilíbrio, 15% capacidade técnica e funcional, 10% histórico, 5% tempo e 5% preferências. O factor de fase tem o mesmo valor para todos os candidatos que passaram o requisito de compatibilidade. O factor temporal distingue o custo de execução por lado. O histórico ausente recebe a explicação HISTORY_UNAVAILABLE e zero pontos no factor. Na pré-visualização as observações são fornecidas pelo especialista ou por um teste sintético. Ainda não há leitura automática de sessões persistidas.

Configure a ordem de sete pesos com training.prescription.weights e a versão base com training.prescription.version. Os limites base de séries directas são configuráveis com training.prescription.general-weekly-sets, training.prescription.hypertrophy-weekly-sets e training.prescription.high-intensity-weekly-sets. A versão calculada identifica os valores efectivos. Esses limites são tectos operacionais experimentais. O objectivo, a fase, a experiência e a recuperação seleccionam ou reduzem os limites. A propriedade training.prescription.frequency-limits configura dias musculares normais, dias sistémicos normais e o tecto em recuperação reduzida. A propriedade training.prescription.intensity-limits configura os tectos de percentagem para iniciantes, restantes e recuperação reduzida. O motor aplica estes limites em conjunto com os da fase. O volume ensaiado separa séries directas e indirectas e verifica também a sua soma como limite conservador.

O cálculo reserva 5 min iniciais e 3 min finais, 30 s entre blocos, 15 s por troca dentro do par e 5 s por mudança de lado. As cadências controladas são expressas em segundos. A cadência rápida recebe uma estimativa de 3 s por repetição, incluindo preparação, e uma sustentação tem uma duração explícita. Os tempos são hipóteses operacionais ProAct. A ordem de escolhas é determinística. A construção é iterativa e pode devolver insuficiência mesmo que exista uma combinação alternativa ainda não encontrada.

## Fontes e limites

A NASM fundamenta o protocolo e a estrutura dos pares nas fases 2 e 5. A evidência da ACSM e da NSCA orienta a individualização da dose, a técnica e a recuperação. Os pesos, as estimativas de transição e os tectos operacionais da ProAct exigem validação profissional antes de qualquer activação. [Modelo NASM OPT](https://www.nasm.org/certified-personal-trainer/the-opt-model) · [Matriz OPT na ProAct](nasm-opt-protocols.md) · [Position stand ACSM](https://pubmed.ncbi.nlm.nih.gov/41843416/) · [Manual NSCA](https://www.nsca.com/contentassets/116c55d64e1343d2b264e05aaf158a91/basics_of_strength_and_conditioning_manual.pdf)

## Exemplos sintéticos medidos pelos testes

Todos os IDs abaixo pertencem exclusivamente às fixtures. As duas semanas têm equipamento disponível vazio. Usa-se uma ficha simulada por padrão e um estado VERIFIED de teste. Os exemplos não estão associados a pessoas. Objectivo, compatibilidade e capacidade estão definidos nos dados sintéticos. Não foi fornecido histórico nem preferência.

### 28 anos, experiência baixa, condição geral, Fase 1, 2 × 20 min

| Dia | Execução | Descanso | Transições | Aquecimento + retorno à calma | Total |
| --- | ---: | ---: | ---: | ---: | ---: |
| Segunda | 7:00 | 2:15 | 1:35 | 8:00 | 18:50 |
| Quarta | 7:00 | 2:15 | 1:35 | 8:00 | 18:50 |

| Músculo | Séries directas | Séries indirectas | Dias directos | Dias indirectos |
| --- | ---: | ---: | ---: | ---: |
| Peitorais | 2 | 0 | 2 | 0 |
| Rombóides | 1 | 0 | 1 | 0 |
| Bíceps | 0 | 1 | 0 | 1 |
| Tríceps | 0 | 2 | 0 | 2 |
| Abdominais | 1 | 0 | 1 | 0 |
| Oblíquos | 0 | 1 | 0 | 1 |
| Erectores espinhais | 0 | 1 | 0 | 1 |
| Glúteos | 1 | 0 | 1 | 0 |
| Quadricípites | 2 | 0 | 2 | 0 |
| Isquiotibiais | 1 | 0 | 1 | 0 |
| Gémeos | 0 | 3 | 0 | 2 |

| Dia | Exercício sintético | Pontos | Justificação |
| --- | --- | ---: | --- |
| Segunda | 1001 · agachamento | 8500 | Acrescenta um padrão à semana. Objectivo 2500, OPT 2000, Equilíbrio 2000, Capacidade 1500, Histórico 0, Tempo 500, Preferência 0. |
| Quarta | 1002 · empurrar horizontal | 8500 | Acrescenta um padrão à semana. Objectivo 2500, OPT 2000, Equilíbrio 2000, Capacidade 1500, Histórico 0, Tempo 500, Preferência 0. |
| Segunda | 1003 · puxar horizontal | 8500 | Acrescenta um padrão à semana. Objectivo 2500, OPT 2000, Equilíbrio 2000, Capacidade 1500, Histórico 0, Tempo 500, Preferência 0. |
| Quarta | 1006 · anti-extensão | 8500 | Acrescenta um padrão à semana. Objectivo 2500, OPT 2000, Equilíbrio 2000, Capacidade 1500, Histórico 0, Tempo 500, Preferência 0. |
| Segunda | 1004 · dobradiça da anca unilateral | 8250 | Acrescenta um padrão à semana. Objectivo 2500, OPT 2000, Equilíbrio 2000, Capacidade 1500, Histórico 0, Tempo 250, Preferência 0. |
| Quarta | 1005 · afundo unilateral | 8250 | Acrescenta um padrão à semana. Objectivo 2500, OPT 2000, Equilíbrio 2000, Capacidade 1500, Histórico 0, Tempo 250, Preferência 0. |
| Segunda | 1002 · empurrar horizontal | 7000 | Repete um padrão com margem de volume. Objectivo 2500, OPT 2000, Equilíbrio 500, Capacidade 1500, Histórico 0, Tempo 500, Preferência 0. |
| Quarta | 1001 · agachamento | 7000 | Repete um padrão com margem de volume. Objectivo 2500, OPT 2000, Equilíbrio 500, Capacidade 1500, Histórico 0, Tempo 500, Preferência 0. |

### 46 anos, experiência alta, hipertrofia, Fase 3, 3 × 45 min

| Dia | Execução | Descanso | Transições | Aquecimento + retorno à calma | Total |
| --- | ---: | ---: | ---: | ---: | ---: |
| Segunda | 9:36 | 17:00 | 3:00 | 8:00 | 37:36 |
| Quarta | 7:12 | 14:00 | 2:15 | 8:00 | 31:27 |
| Sexta | 9:36 | 17:00 | 3:00 | 8:00 | 37:36 |

| Músculo | Séries directas | Séries indirectas | Dias directos | Dias indirectos |
| --- | ---: | ---: | ---: | ---: |
| Peitorais | 9 | 0 | 3 | 0 |
| Rombóides | 9 | 0 | 3 | 0 |
| Bíceps | 0 | 9 | 0 | 3 |
| Tríceps | 0 | 9 | 0 | 3 |
| Abdominais | 9 | 0 | 3 | 0 |
| Oblíquos | 0 | 9 | 0 | 3 |
| Erectores espinhais | 0 | 9 | 0 | 3 |
| Glúteos | 6 | 0 | 2 | 0 |
| Quadricípites | 9 | 0 | 3 | 0 |
| Isquiotibiais | 9 | 0 | 3 | 0 |
| Gémeos | 0 | 15 | 0 | 3 |

| Dia | Exercício sintético | Pontos | Justificação |
| --- | --- | ---: | --- |
| Segunda | 1001 · agachamento | 8500 | Acrescenta um padrão à semana. Objectivo 2500, OPT 2000, Equilíbrio 2000, Capacidade 1500, Histórico 0, Tempo 500, Preferência 0. |
| Quarta | 1002 · empurrar horizontal | 8500 | Acrescenta um padrão à semana. Objectivo 2500, OPT 2000, Equilíbrio 2000, Capacidade 1500, Histórico 0, Tempo 500, Preferência 0. |
| Sexta | 1003 · puxar horizontal | 8500 | Acrescenta um padrão à semana. Objectivo 2500, OPT 2000, Equilíbrio 2000, Capacidade 1500, Histórico 0, Tempo 500, Preferência 0. |
| Segunda | 1006 · anti-extensão | 8500 | Acrescenta um padrão à semana. Objectivo 2500, OPT 2000, Equilíbrio 2000, Capacidade 1500, Histórico 0, Tempo 500, Preferência 0. |
| Quarta | 1004 · dobradiça da anca unilateral | 8250 | Acrescenta um padrão à semana. Objectivo 2500, OPT 2000, Equilíbrio 2000, Capacidade 1500, Histórico 0, Tempo 250, Preferência 0. |
| Sexta | 1005 · afundo unilateral | 8250 | Acrescenta um padrão à semana. Objectivo 2500, OPT 2000, Equilíbrio 2000, Capacidade 1500, Histórico 0, Tempo 250, Preferência 0. |
| Segunda | 1002 · empurrar horizontal | 6750 | Repete um padrão com margem de volume. Objectivo 2500, OPT 2000, Equilíbrio 250, Capacidade 1500, Histórico 0, Tempo 500, Preferência 0. |
| Quarta | 1001 · agachamento | 6750 | Repete um padrão com margem de volume. Objectivo 2500, OPT 2000, Equilíbrio 250, Capacidade 1500, Histórico 0, Tempo 500, Preferência 0. |
| Sexta | 1006 · anti-extensão | 6750 | Repete um padrão com margem de volume. Objectivo 2500, OPT 2000, Equilíbrio 250, Capacidade 1500, Histórico 0, Tempo 500, Preferência 0. |
| Segunda | 1003 · puxar horizontal | 6750 | Repete um padrão com margem de volume. Objectivo 2500, OPT 2000, Equilíbrio 250, Capacidade 1500, Histórico 0, Tempo 500, Preferência 0. |
| Quarta | 1003 · puxar horizontal | 6643 | Repete um padrão com margem de volume. Objectivo 2500, OPT 2000, Equilíbrio 143, Capacidade 1500, Histórico 0, Tempo 500, Preferência 0. |
| Sexta | 1001 · agachamento | 6643 | Repete um padrão com margem de volume. Objectivo 2500, OPT 2000, Equilíbrio 143, Capacidade 1500, Histórico 0, Tempo 500, Preferência 0. |
| Segunda | 1004 · dobradiça da anca unilateral | 6500 | Repete um padrão com margem de volume. Objectivo 2500, OPT 2000, Equilíbrio 250, Capacidade 1500, Histórico 0, Tempo 250, Preferência 0. |
| Quarta | 1006 · anti-extensão | 6643 | Repete um padrão com margem de volume. Objectivo 2500, OPT 2000, Equilíbrio 143, Capacidade 1500, Histórico 0, Tempo 500, Preferência 0. |
| Sexta | 1002 · empurrar horizontal | 6643 | Repete um padrão com margem de volume. Objectivo 2500, OPT 2000, Equilíbrio 143, Capacidade 1500, Histórico 0, Tempo 500, Preferência 0. |
| Segunda | 1005 · afundo unilateral | 6500 | Repete um padrão com margem de volume. Objectivo 2500, OPT 2000, Equilíbrio 250, Capacidade 1500, Histórico 0, Tempo 250, Preferência 0. |
| Sexta | 1004 · dobradiça da anca unilateral | 6393 | Repete um padrão com margem de volume. Objectivo 2500, OPT 2000, Equilíbrio 143, Capacidade 1500, Histórico 0, Tempo 250, Preferência 0. |

## Hipertrofia V1 em dois dias

Se a primeira pesquisa não encontrar uma semana completa com recuperação normal, o motor reserva cinco minutos por sessão ao selecionar os exercícios principais e volta a procurar uma combinação. O cálculo final inclui o trabalho de estabilidade do tronco e respeita a duração disponível. Continuam obrigatórias a elegibilidade individual, a cobertura e a revisão profissional.

A revisão do manual não requer novas capturas nem alterações ao PDF. O formulário, os passos de utilização e as permissões mantêm-se.
