# Fila prioritária de revisão profissional

## Training #12 · comparação de cinco dias em DEV

O perfil de teste pede 75 minutos principais por dia e dispõe de todos os equipamentos. Das 29 fichas verificadas, 25 eram elegíveis. O motor admitiu 15 das 85 propostas técnicas na simulação isolada. As propostas continuam pendentes de avaliação humana. O ensaio não consulta rejeições atuais do catálogo instalado.

| Cenário | Principal semanal | Sessão mais curta |
| --- | ---: | ---: |
| Fichas verificadas antes da redistribuição | 2h03m14s | 21m10s |
| Fichas verificadas após redistribuição | 2h12m38s | 21m54s |
| #206 e #210 em avaliação | 2h19m24s | 26m00s |
| Todas as propostas elegíveis em avaliação | 2h26m53s | 18m30s |

Para revisão, começar por **#206 Gémeos na máquina** e **#210 Crossover na polia média**. O par empata com outras sete combinações no total e na duração mínima. A alternativa #294 Gémeos sentado na máquina com #210 obteve os mesmos tempos. Confirmar identidade, movimento, equipamento, grupos diretos e indiretos, limitações, elegibilidade por fase, referências e vídeo. Verificar as decisões existentes antes de considerar qualquer alteração. Nenhum cenário satisfaz os 375 minutos semanais.

Na distribuição personalizada, o motor compara variantes do mesmo padrão e dos mesmos músculos principais quando um músculo auxiliar já atingiu o limite semanal. Só aceita uma semana com maior duração principal, menor desvio global e sem encurtar a sessão mínima. Dias individuais podem ficar mais curtos. Antes de aprovar, reveja as repetições da mesma variante, a tolerância e a distribuição por dia. O cenário verificado ficou com 21m54s, 32m30s, 27m27s, 23m20s e 27m27s. O tempo das restantes fases não entra nesta soma.

Para reproduzir, executar `IntelligentPrescriptionTest#fitnessCoexistence` com `-Dtraining.comparison=true` e `-Dfitness.snapshot` a apontar para o conjunto de 29 fichas verificadas. O relatório `target/proposal-review.txt` mantém-se separado do relatório do Coordinator. A comparação utiliza apenas propostas selecionadas individualmente, até oito, para formar os pares. A redistribuição automática não se aplica a fichas inferidas. A revisão mantém as capturas e o PDF porque não mudaram a interface, as permissões ou os passos de utilização.

Inventário de referência com 453 IDs. As linhas são pedidos de revisão. Os títulos e categorias são os originais. A hipótese de cobertura não atribui compatibilidade NASM, contraindicação ou VERIFIED.

| Objectivo de cobertura | Fichas candidatas | Revisão solicitada |
| --- | --- | --- |
| Agachamento e afundo | #49 Agachamento Livre · #55 Lunge / Afundo · #79 Agachamento Goblet · #80 Agachamento Búlgaro · #85 Equilíbrio Unipodal · #146 Step Up · #190 Jump Squat · #287 Agachamento Frontal · #341 Step-Down Excêntrico · #448 Step-Up Baixo com Foco no Alinhamento do Joelho | Cobrir controlo, resistência, força e pares de potência |
| Dobradiça e elevação da anca | #2 Stiff com Halteres · #81 Glute Bridge · #121 Ponte Unipodal · #316 Ponte Pélvica com Isometria | Rever apoios, adaptação e técnica com carga |
| Empurrar e puxar horizontal | #0 Flexões Inclinado · #37 Bench Press Halters · #44 Remada Curvada · #59 Face Pull · #68 Y-W-T · #78 Face Pull Pronado · #215 Chest Press Machine · #401 Supino Plano com Halteres com Rotação Neutra | Rever variantes estáveis e com maior estabilização |
| Empurrar e puxar vertical | #42 Puxada na Maquina · #48 Pull-ups · #57 Desenvolvimento com Halteres · #76 Puxada Neutra · #82 Arnold Press · #227 Landmine Press Unilateral · #269 Puxada Assistida (Pull-up Assistido) · #275 Push Press | Rever assistência, variantes com menos equipamento e técnica avançada |
| Estabilidade e controlo do tronco | #14 Suitcase Carry · #31 Bird Dog com Rotação · #65 Dead Bug · #70 Prancha Abdominal · #71 Bird Dog · #120 Bird Dog com Rotação · #196 Pallof Press · #254 Pallof Press Ajoelhado · #321 Prancha Abdominal com Apoio de Joelhos · #421 Prancha Frontal com Cotovelos em Bola Suíça · #422 Dead Bug com Pausa Isométrica e Pressão no Joelho | Rever anti-extensão, anti-rotação e lateralidade |
| Ombro e amplitude | #66 Cat Cow · #69 Rotação Externa · #125 Mobilidade Torácica em Quatro Apoios · #129 Isquiotibiais em Pé · #312 Deslizamento Neural do Nervo Femoral · #313 Deslizamento Neural do Nervo Ciático · #324 Alongamento Ativo de Isquiotibiais em Supino · #326 Rotação Interna de Ombro com Elástico · #328 Alongamento do Quadrado Lombar em Cadeira · #329 Thread the Needle (Passar a Agulha) | Confirmar identidade, direcção da resistência e correspondência do vídeo |
| Potência, locomoção e equipamento | #18 Skater Jumps · #24 Kettlebell Snatch · #25 Kettlebell Clean and Press · #27 Sandbag Carry · #189 Battle Rope · #191 Remo Curto Intervalado · #194 Sprint na Bike Estática · #199 Passadeira · #201 Remo | Rever aterragem, contraste de cargas, equipamentos e segurança |

## Ordem de trabalho

1. Confirmar identidade e segurança dos IDs 31, 120, 69 e 326. Rever separadamente rotações interna e externa.
2. Confirmar variantes de baixa exigência técnica e sem equipamento, e pares para Fases 2 e 5.
3. Equilibrar padrões de movimento, equipamento, dificuldade e cobertura de objectivos. Verificar os campos de fase, capacidade funcional e experiência de cada revisão.
4. Submeter a matriz de cobertura a um profissional antes de usar as fichas no motor normal.

O estado VERIFIED de uma ficha só se aplica à revisão assinada. A disponibilidade de vídeo e o enquadramento NASM são verificados separadamente. A análise do catálogo e dos rascunhos existentes não estabelece que haja candidatos suficientes para todos os objectivos ou idades.

## Referências partilhadas

| Grupo de referência | IDs | Disponibilidade e título público previamente observados | Movimento confirmado |
| --- | --- | --- | --- |
| 89260c0c31e2 | 71, 330 | SEM_ID_YOUTUBE | Pendente |
| a618a3964591 | 51, 320 | SEM_ID_YOUTUBE | Pendente |
| 9d00f01e55c6 | 66, 328 | SEM_ID_YOUTUBE | Pendente |
| 38fcf6e9f281 | 59, 78 | SEM_ID_YOUTUBE | Pendente |
| c87c5b693ac7 | 100, 323 | SEM_ID_YOUTUBE | Pendente |
| df9c37230a91 | 55, 95 | SEM_ID_YOUTUBE | Pendente |
| 3cc93d9255a5 | 70, 321 | SEM_ID_YOUTUBE | Pendente |
| 555cdc164ad9 | 68, 315 | SEM_ID_YOUTUBE | Pendente |
| 142c96d93d14 | 67, 325 | SEM_ID_YOUTUBE | Pendente |
| 2c8192286ec1 | 129, 312, 313, 324 | Mobilidade 16 - Alongamento de Isquiotibiais em pé | Pendente |
| 9ee1b72d1b90 | 125, 329 | 3 exercícios de MOBILIDADE torácica #alongamento #exercicio #fisioterapia #mobilidade | Pendente |
| 3f6bda36a092 | 69, 326 | 404 | Pendente |
| 93614c45ab04 | 120, 121, 123, 124, 126, 189, 190, 191, 193, 194, 319, 322 | M - Walking Lunge & Reach | Pendente |
| 2ac694c12e9c | 81, 316 | How To Do A Glute Bridge | The Right Way | Well+Good | Pendente |

O #31 usa referência distinta do #120 apesar da colisão nominal. Os #69 e #326 apontavam para a mesma referência indisponível. O título do grupo do #120 divergia dos rótulos de vários dos 12 exercícios. Estes indícios de disponibilidade e título não mostram o movimento. Não houve substituições automáticas nem alteração das referências.
