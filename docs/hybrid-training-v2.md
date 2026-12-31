# ProAct Hybrid Training Engine V2 · proact-hybrid-2.2

## Âmbito DEV

Política opcional da cadeia existente. Usar perfil dev ou test isolado, training.prescription.hybrid-dev=true, training.prescription.commercial=false, training.prescription.v1-only=false e training.ai.personalization.provider.enabled=false. Para guardar rascunhos no laboratório usar training.prescription.persistence=true. No Vite DEV usar VITE_TRAINING_HYBRID=true e VITE_TRAINING_V1=false. Não modificar o ambiente partilhado para executar o ensaio. Definir training.prescription.catalog-ids com o perímetro autorizado. Na sua ausência o filtro não devolve candidatos. A configuração comercial V1 continua separada. A versão V2 acompanha a revisão em hybridReview. O formato base e a versão dos protocolos continuam a identificar as regras de origem. Sem migração de dados.

## Prioridade e evidência

1. Autorizações, triagem e limites funcionais prevalecem. O histórico profissional e a preparação observada condicionam a transição. Não atribuir fases por idade ou profissão. A revisão não substitui associação, autorização comercial ou validade.
2. O catálogo verificado e não arquivado limita a escolha. A V2 exclui inferência editorial e exige trabalho associado ao objetivo na semana. A ausência de solução impede a prescrição. Uma proposta técnica ainda pode ter lacunas de cobertura a rever.
3. [NASM OPT](https://www.nasm.org/certified-personal-trainer/the-opt-model) estrutura os cinco protocolos de ProtocolRegistry. Preservar os pares força e estabilidade em OPT 2 e força e potência em OPT 5. [NSCA](https://www.nsca.com/education/articles/kinetic-select/intensity-or-resistance/) enquadra a relação entre intensidade e objetivo. A intenção explosiva não autoriza extrapolar a carga de outra variante.
4. [ACSM](https://pubmed.ncbi.nlm.nih.gov/21694556/) orienta a revisão FITT-VP em adultos elegíveis. Conferir frequência semanal, intensidade relativa e esforço, segundos por dia, tipo de estímulo, séries diretas e indiretas e decisão de progressão. Menos de dois dias de força origina alerta. A disponibilidade indica um teto. Sem registos de atividade aeróbia não inferir cumprimento de metas semanais.
5. RecoveryPolicy prevalece sobre ProgressionPolicy. A fadiga reduz a dose dentro da fase. Sintomas que exijam suspensão impedem progressão. Histórico desconhecido não prova tolerância. Só propor mais repetições com exposições comparáveis, técnica, reserva e recuperação suficientes. Não transferir o aumento entre doses distintas. Carga e volume exigem revisão. A manutenção bloqueia aumentos automáticos de repetições.
6. [Periodização](https://pubmed.ncbi.nlm.nih.gov/35044672/) e [treino concorrente](https://pubmed.ncbi.nlm.nih.gov/34757594/) informam as opções. A regra local de ondulação baixa uma repetição até ao mínimo e usa o limite inferior da intensidade relativa em sessões alternadas de OPT 3 quando a recuperação e a experiência o permitem. Não é uma dose universal. O modo linear depende da reavaliação. Nos blocos OPT 4 e 5 a transição e o aumento ficam sujeitos a revisão. Não há calendário plurissemanal automático. A janela aeróbia proposta é o maior intervalo num dia disponível sem sessão, com desempate pelo dia da semana. Ver os critérios adicionais da versão 2.2. Perda de gordura é um objetivo complementar, sem garantia de resultado.

## Reproduzir a matriz

Exportar localmente de DEV, em leitura, um array JSON ordenado por ID com id, name, revision e metadata apenas dos IDs autorizados de exercícios ativos com metadados VERIFIED. Não exportar clientes. Executar IntelligentPrescriptionTest#verifiedDevMatrix com hybrid.catalog apontando para esse ficheiro e hybrid.pg.url apontando para uma instância PostgreSQL descartável em 127.0.0.1, base exclusiva hybrid_engine_test. O ensaio cria e remove o esquema nessa instância. Nunca usar uma base persistente. O relatório técnico fica em target/hybrid-matrix.txt.

Cada combinação usa três dias com 75 minutos, capacidade independente e duas observações sintéticas favoráveis, sem variantes explosivas observadas. As idades e os equipamentos reais do cliente não são inferidos. A matriz exercita o planeamento Java e a revalidação com repositórios JPA. Não equivale a revisão profissional nem a teste comercial de ponta a ponta. Ver [exemplos do laboratório](hybrid-examples.md).

## Resultado do ensaio com PostgreSQL 17

O perímetro configurado continha 20 IDs verificados, excluindo 18 registos sintéticos também marcados VERIFIED. Com o filtro híbrido ativo, uma lista de IDs ausente impede a geração. A avaliação usa o catálogo, sem propostas editoriais. Nos perfis avançados de hipertrofia com os seis padrões disponíveis o planeador procura uma semana completa. A cobertura incompleta impede geração associada e associação de rascunhos híbridos. As durações correspondem ao resultado do orquestrador antes de edições.

Cada célula indica quantos níveis de experiência produziram rascunho. Dois significa intermédio e avançado. Nenhum cenário iniciante gerou proposta.

| Fase e objetivo | Corpo | Tapete e banda | Halteres e banco | Ginásio |
|---|---:|---:|---:|---:|
| 1 · Condição geral | 2 | 2 | 2 | 2 |
| 1 · Resistência | 2 | 2 | 2 | 2 |
| 1 · Mobilidade | 0 | 0 | 0 | 0 |
| 1 · Equilíbrio | 0 | 0 | 0 | 0 |
| 2 · Condição geral | 0 | 0 | 0 | 2 |
| 2 · Força | 0 | 0 | 0 | 2 |
| 2 · Resistência | 0 | 0 | 0 | 2 |
| 3 · Hipertrofia | 0 | 0 | 2 | 2 |
| 4 · Força | 0 | 0 | 0 | 2 |
| 5 · Potência | 0 | 0 | 0 | 0 |

Dos 120 casos, 70 não tinham exercícios elegíveis suficientes, 16 não tinham trabalho adequado ao objetivo e 6 falharam por seleção ou duração. Só a hipertrofia avançada em ginásio cobriu os seis padrões, os isquiotibiais e o tronco. Outros 27 resultados são incompletos. O teste de manutenção verifica gravação e releitura de um rascunho privado em JSONB. A perda de gordura não foi testada como desfecho. O ensaio integrado posterior encontra-se no relatório de continuação DEV.

Não promover este motor a produção. Não usar os exemplos como prescrição aprovada.

## Continuação DEV 2.2

O motor recusa guardar uma nova geração ou revisão híbrida com cobertura incompleta, incluindo rascunhos privados. A [matriz de lacunas](hybrid/lacunas.csv) descreve os resultados anteriores ao bloqueio de persistência. A [fila de revisão](hybrid/fila.csv) é consultiva. Não inclui o piloto 520 nem substitui metadados ou vídeos.

### Limites da fila

A análise percorreu 786 propostas e comparou os padrões explicitamente identificáveis de 30 candidatas com os 27 rascunhos parciais. O algoritmo de cobertura de conjuntos encontra o menor grupo que cobre simultaneamente as lacunas dos rascunhos cujos padrões têm todos uma correspondência nessa seleção. A prioridade editorial e o estado audiovisual ajudam a desempatar. Os outros 92 perfis foram caracterizados por fase, nível, equipamento e inventário. Não há rascunho que permita atribuir-lhes uma probabilidade de sucesso.

O teto de sete combinações adicionais é estrutural. As seis combinações OPT 2 exigem pares complementares de força e estabilidade e passam novamente pelas restrições de dose e recuperação. A ausência de um padrão no rascunho não prova que falte no catálogo. Rever primeiro 243, depois reavaliar o planeamento dos pares antes de pedir as cinco revisões condicionais. Confirmar a dificuldade da variante Pike ou Diamond individualmente quando aplicável. Não inferir capacidade ou equipamento de uma correspondência nominal.

Para a resistência cardiovascular, rever em separado a proposta DEV 200, Cycling. Confirmar modalidade contínua, equipamento, contraindicações, classificação de locomoção e objetivo de resistência. Não contar como desbloqueio de força. O motor só propõe uma dose para um ID elegível, com equipamento compatível, tolerância observada na revisão atual e recuperação favorável. A proposta local usa 5 minutos leves no início e no fim, até 20 minutos moderados, sem exceder o tempo disponível. Confirmar o esforço pelo [teste da conversa do CDC](https://www.cdc.gov/physical-activity-basics/measuring/index.html). Esta sessão não representa uma meta semanal completa nem entra automaticamente no treino executável.

A referência de quatro semanas é independente da validade. Cada semana mostra séries de trabalho, repetições dinâmicas sem isometrias e duração total do treino de força. A recuperação insuficiente impede aumentos. O modo ondulatório permite propor semanas 2 e 4 mais leves, revalidadas em Java, sem alteração automática da dose executável. Confirmar novas observações antes de aumentar cargas ou avançar de fase.

### Validação

No laboratório isolado, Gateway, Auth, Billing e PostgreSQL reais. A versão 2.1 criou e associou um plano de teste, confirmou a revisão sintética, ativou e registou execução. Após duas observações sintéticas completas, a renovação reduziu a frequência de três para duas sessões. Na versão 2.2 repetiu-se apenas o percurso afetado pela gravação dos totais semanais. O plano renovado foi reaberto com quatro semanas e 27 séries semanais de trabalho. O conteúdo e o estado dos planos anteriores mantiveram-se. O teste não efetuou cobranças nem usou clientes reais.

### Após revisão profissional

Confirmar ID, revisão, autorização, padrões, equipamento, evidência de fase e restrições. Só após aprovação explícita e inclusão no perímetro DEV, repetir verifiedDevMatrix com a nova exportação e atualizar a fila. A entrada de ops/hybrid-review.mjs recebe por ordem o ficheiro das propostas, target/hybrid-matrix.txt, a pasta de relatórios e o catálogo ativo. Os ficheiros operacionais locais ficam fora do Git. A fila não atualiza a base de dados.

## DEV 2.3 — cobertura e treino concorrente

O perímetro DEV predefinido COVERAGE_V23 contém os 26 identificadores de referência e as cinco propostas necessárias no cenário otimizado. Uma versão alternativa pode ser indicada em training.prescription.previous-catalog-ids. A interseção com o catálogo elegível permite reconstruir e revalidar uma solução anterior. O motor recalcula o plano de referência a partir dos candidatos atualmente elegíveis antes de explorar alternativas. Nenhum ID concede elegibilidade. Alterações de revisão ou contexto exigem nova validação. Nunca reutilizar uma dose sem revalidar revisões, contexto e limites.

A pesquisa dá prioridade aos requisitos com menos alternativas. Testa blocos completos e a inclusão do trabalho de tronco. O limite de 2400 tentativas por pesquisa não prova impossibilidade. Distinguir falta de opções elegíveis, observação de potência em falta e conflito de restrições. Não guardar resultados parciais.

Redução de massa gorda combina a base de força de condição geral com uma proposta FITT-VP em dia livre. Exige pelo menos três dias, recuperação adequada e tolerância documentada. Não garante perda de peso. Rever o volume antes de progredir.

Comparação isolada com as mesmas 120 condições por conjunto de 30, 50, 75 e 100 propostas. Mantiveram-se as oito soluções completas em cada conjunto. A matriz original não inclui o novo objetivo autónomo. Não equivale a aprovação profissional.

### Revisão consolidada DEV

A matriz isolada de 3 dias de 75 min com recuperação normal preservou 8/120 resultados completos. Ver hybrid/cobertura-otimizada.csv (kit 3, ginásio completo, + separa parceiros). A seleção minimiza as propostas para cobrir os domínios obrigatórios das oito condições viáveis entre 252 entradas estruturadas, incluindo 26 de base. Não extrapolar para as restantes fichas sem metadados compatíveis. O conjunto simulado não confere autorização de uso. Cycling 200 requer revisão adicional e tolerância observada. Os 12 casos OPT 5 não têm observações de potência.

## Adenda 2.3 — Hipertrofia P7 e P8

A seleção exige histórico compatível, recuperação READY, três sessões e avaliação elegível. P7 corresponde ao nível intermédio e P8 ao avançado. Sem recuperação demonstrada, aguarde ou reavalie. Não substitua o histórico por declarações arbitrárias. A aprovação do modelo não aprova o plano individual.

| Percurso | Seg, qua e sex (min:s) | Repetições dinâmicas nas semanas 1 a 4 |
|---|---|---|
| P7 | 48:43, 47:22, 46:16 | 510, 456, 510, 456 |
| P8 | 57:12, 53:52, 55:44 | 536, 480, 536, 480 |

A preparação padrão já está contabilizada. Não importar a preparação de outro plano. Uma prescrição diferente requer revisão individual fora do percurso controlado. A associação continua sujeita à validação do destinatário. Confirmar a revisão, validade e acesso Fitness antes da ativação.

### Operação e reversão

V2 desligado por omissão. O V1 mantém training.catalog.dynamic=true, training.prescription.v1-only=true e persistence=true, sem catalog-ids global. Para V2, fitness-controlled=true e fitness-routes=P7,P8 sob training.prescription. Manter hybrid-dev e fornecedores externos desligados. Perfil de ensaio test,fitness-lab com commercial=false. Produção requer autorização, perfil prod e commercial=true. Sem fitnessRoute no pedido aplica-se o V1. O especialista indica P7 ou P8 em fitnessRoute para selecionar o subconjunto aprovado. Uma opção inválida ou incompatível é recusada. Os 19 registos têm de estar VERIFIED nas revisões aprovadas. A revisão do vídeo é independente. Reversão imediata da seleção via fitness-controlled=false, preservando o V1, os dados e os IDs.

Produção exige autorização específica, imagem validada segundo deployment.md, cópia de segurança, revisão dos pins e registo da imagem e configuração anteriores. Nunca ativar hybrid-dev em produção. Para reverter, restaurar em conjunto a configuração anterior completa e a imagem anterior autorizada, sem apagar prescrições nem reverter dados. Verificar saúde, acesso e histórico. Sem migrações.

## Avaliação dos cinco protocolos em DEV

Num processo isolado com PostgreSQL de teste e as 29 fichas verificadas, acrescentar aos argumentos Spring `--spring.profiles.active=dev,training-lab --spring.config.additional-location=file:./docs/training-lab.properties` a partir da raiz do serviço. Para sair, retirar ambos os argumentos e reiniciar o processo de teste. Não alterar ambientes partilhados. Os modos comercial e V1 exclusivo continuam a impedir a política híbrida. O ficheiro externo desliga os fornecedores de IA indicados e não integra o artefacto.

A matriz de 120 cenários produziu duas pré-visualizações completas de hipertrofia em 12. Estabilização (48) e força máxima (12) ficaram limitadas pelo core ou pelos padrões de movimento elegíveis. Força-resistência (36) exige também pares compatíveis, incluindo extensão da anca e trabalho direto dos posteriores da coxa. Potência (12) exige observações técnicas do profissional. Corrigir uma lacuna não garante que as restantes verificações passem.

Os cinco protocolos geraram seis fases com dados sintéticos adequados. Esta prova não certifica o catálogo para todos os objetivos nem comprova cinco sessões de 75 minutos principais. Manter a revisão profissional. Sem alterações à interface, permissões ou instruções de utilização da aplicação, pelo que se conservam as capturas e o PDF atuais.

### Pré-validação técnica da matriz de 29 fichas

O teste verifiedDevMatrix gera target/protocol-review.txt para nível HIGH com equipamento completo. Os pares indicam compatibilidade estrutural antes da validação da semana. A opção de teste -Dtraining.simulatePair=true pressupõe a ficha 150 sem extensões no PostgreSQL descartável e escreve apenas target/simulation-only-pair.txt para a hipótese. Não importar o resultado para o catálogo.

- Força-resistência. A ficha 243 não tem segundo exercício compatível no conjunto original. Simular apenas a extensão da 150 (Good Morning) para STRENGTH_ENDURANCE e HIGH permitiu pré-visualizações revalidadas para ENDURANCE, STRENGTH e GENERAL_FITNESS, três dias e equipamento completo. Avaliar profissionalmente a adequação da sequência, técnica sob carga, fadiga e dosagem antes de decidir sobre a extensão. O ensaio não mede cinco dias de hipertrofia nem comprova 75 minutos principais.
- Estabilização. Rever as lacunas de agachamento, extensão da anca, posteriores, puxada vertical e empurrar vertical. Para mobilidade e equilíbrio faltam opções elegíveis para o objetivo.
- Força máxima. Rever padrões de extensão da anca, posteriores, puxadas horizontal e vertical e empurrar vertical. Nenhuma puxada vertical das fichas 42, 48, 76 e 177 tem atualmente esta fase ou estabilização.
- Potência. Nenhuma das 29 fichas indica POWER em optPhases. Exige variantes elegíveis e observações reais do profissional, separadas por cliente.

Nenhuma alteração clínica autorizada por este relatório.

### Simulação de cobertura por fase

Em verifiedDevMatrix, -Dtraining.simulateCoverage=true testa extensões temporárias em memória para HIGH, três dias, equipamento completo e objetivo de 75 minutos principais por sessão. O resultado separado fica em target/simulation-only-coverage.txt. Não usar como autorização de ficha ou prescrição.

- Estabilização com 79, 136, 177, 243 e 55. Equilíbrio, resistência e condição física geral geraram pré-visualizações revalidadas. Mobilidade ficou sem exercícios para o objetivo.
- Força máxima com 44, 57, 48 e 243. Força gerou pré-visualização revalidada.
- Nenhuma sessão atingiu 75 minutos. O ensaio avalia os conjuntos, sem atribuir eficácia individual às extensões. As propostas técnicas consultadas também não têm objetivo MOBILITY nem fase POWER.

A revisão profissional deve decidir cada extensão individualmente. Repetir a avaliação com o subconjunto efetivamente aprovado antes de qualquer utilização. Sem alterações aos manuais de utilização ou à interface.

### Potência e mobilidade

Quando faltam observações das variantes de potência, o planeador base devolve POWER_OBSERVATION_REQUIRED antes de procurar combinações. Confirmar a observação individual pelo profissional. Alterar a duração não corrige essa falta. A mobilidade passa com fichas sintéticas específicas. Nenhum destes ensaios cria fichas, observações ou autorizações reais.

Uma pré-visualização válida pode continuar abaixo do tempo pedido. Consultar o défice semanal e os tempos principais por dia antes de rever a prescrição. A meta de cinco blocos principais de 75 minutos permanece por satisfazer. Revisão do manual sem mudança de passos, interface ou permissões, mantendo capturas e PDF.
