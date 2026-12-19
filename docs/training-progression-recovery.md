# Progressão e recuperação do treino

## Arquitectura

| Componente | Responsabilidade |
|---|---|
| TrainingHistoryService | Regista sessões e séries, resolve a identidade, verifica o plano e a revisão do catálogo, separa as fontes e assegura idempotência. |
| RecoveryPolicy | Calcula sinais recentes de recuperação, volume, intensidade registada, frequência directa, desempenho comparável e tempo desde a última sessão. Identifica situações que exigem suspensão e avaliação profissional. |
| ProgressionPolicy | Decide separadamente sobre manutenção, repetições, carga, volume, dificuldade, regressão, deload e suspensão. Só propõe aumentos com exposições comparáveis. |
| TrainingProgressionService | Obtém o histórico autorizado, substitui os sinais de histórico fornecidos no pedido, avalia a fase com PhaseTransitionService e chama o PrescriptionOrchestrator. |

O caminho de teste está em /api/v1/planos/{planId}/historico-estruturado. Exige perfil Spring dev ou test, ausência de prod e production, e training.progression.preview=true. Por omissão, o controlador fica indisponível. O GET em versao obtém a impressão digital da prescrição executável. O PUT com identificador de sessão é idempotente. O GET lê o histórico desse plano. O POST em progressao exige um especialista e depende da sua atribuição ao plano. Gera uma pré-visualização e recomendações sem persistir um novo plano, alterar a fase ou aprovar execução clínica. A IA fica fora das decisões.

A identidade é obtida do Bearer verificado e resolvida para uma conta com ID estável. O titular e o especialista atribuído podem registar sessões apenas quando o plano está executável. As regras já existentes impedem execução de um plano clínico sem revisão válida e publicação. A leitura do histórico anterior exige a titularidade ou atribuição actual, mesmo quando o plano deixou de estar executável. A partilha do histórico recente entre planos usa exclusivamente o ID estável do praticante, e o acesso bruto é limitado ao plano consultado.

## Dados e migração

A V8 acrescenta registos em registos.training_session_observation com a chave de sessão, o ID do plano, a impressão SHA-256 da prescrição, o instante de execução, a segunda-feira UTC da respectiva semana, a data de registo, o autor e a carga JSON por série. A chave de idempotência e a ocorrência exacta do treino têm índices únicos. O serviço bloqueia a linha do plano para serializar gravações concorrentes, e o PostgreSQL protege também as restrições de unicidade. O mesmo identificador e conteúdo repetem a resposta gravada. Alterar o conteúdo ou usar outro identificador para a mesma ocorrência devolve conflito. As entradas ficam imutáveis.

O registo guarda ID e revisão VERIFIED corrente da ficha, número da série, valores de esforço e cargas medidos ou declarados, repetições realizadas, duração, instante de cada série quando disponível, técnica, sintomas, tolerância e conclusão. Os alvos derivam da prescrição que estava em vigor no momento da gravação. Uma carga cuja unidade não esteja explícita ou um alvo textual que não seja interpretável fica por preencher. As datas de séries em falta também ficam por preencher. A observação identifica se a fonte é o praticante ou o profissional. Fadiga, sono e dor percebida são declarações do praticante, mesmo quando introduzidas pelo profissional. A classificação de conclusão e a semana ficam identificadas como cálculo do sistema.

A V8 é aditiva. Para reverter, desactivar o controlador e conservar os dados. Se houver necessidade posterior de remover a tabela, fazer primeiro uma exportação restrita e usar uma migração compensatória. Os planos e sessões antigos mantêm os seus percursos de leitura. As sessões antigas sem identidade, revisão e dose estruturadas ficam fora do cálculo. Uma sessão nova só pode ser atribuída a um dia que identifique inequivocamente os exercícios por ID. Os 453 exercícios e as referências originais ficam preservados.

A geração legada conserva a semana registada e deixa de impor deload pela posição num ciclo fixo. Apresentar um novo plano ou repetir a mesma pré-visualização não cria uma sessão, não altera a semana de execução e não confirma uma progressão.

## Regras aplicadas

- As exposições para progresso dizem respeito à mesma fase, exercício, revisão, dose comparável e dias distintos. Precisam de técnica controlada observada por profissional, tolerância, ausência de sinais preocupantes e evidência disponível de reserva de esforço. O máximo de registos lidos é 100 e a janela de comparação é de 28 dias. O histórico recente fornecido pelo cliente não substitui o persistido.
- Na dupla progressão, a primeira opção é uma repetição extra dentro do intervalo. Depois de duas exposições comparáveis por defeito no topo do intervalo de hipertrofia, a política propõe uma carga para revisão. O passo por omissão é 2% e o equipamento e os incrementos disponíveis devem ser confirmados pelo especialista antes de aplicar carga absoluta. A pré-visualização só aplica automaticamente uma proposta de repetições por exercício após passar pelo PrescriptionValidator; a carga, o volume e a dificuldade exigem revisão.
- Três exposições estáveis podem justificar rever mais uma série em hipertrofia, dentro do protocolo. A técnica degradada ou a má tolerância retiram o exercício da selecção recente quando a revisão coincide. A regressão proposta usa apenas relações do catálogo oficial com alternativas que continuam elegíveis. Uma variante substituta começa com o seu próprio histórico.
- A recuperação analisa os últimos 7 dias e compara com o período anterior quando há dados. Uma recuperação reduzida baixa limites no WeeklyPrescriptionPlanner. Incompletude repetida ou combinação de factores de recuperação pode justificar deload. A dor muscular habitual é distinta de sintomas classificados como preocupantes e de limitação funcional. Os últimos justificam suspensão e avaliação profissional. O motor não diagnostica.
- O PhaseTransitionService usa a fase observada, o objectivo e a preparação técnica, com observações profissionais do treino. A pré-visualização não escolhe automaticamente a fase pela passagem do tempo. Se a recuperação impedir a dose mínima da fase pedida, a prescrição pode ficar suspensa até nova avaliação.

As janelas, os cortes de esforço, as condições de volume e os passos de progressão são regras experimentais da ProAct. A NASM descreve uma estratégia 2-for-2 com um limiar diferente. A ACSM fundamenta a progressão de resistência em adultos saudáveis. O estudo Delphi fundamenta a possibilidade de ajustar a dose de deload à resposta do praticante. [NASM](https://www.nasm.org/resource-center/blog/training/progressive-overload-explained-programming-progress-for-every-client) · [ACSM](https://pubmed.ncbi.nlm.nih.gov/41843416/) · [Bell et al., consenso sobre deload](https://link.springer.com/article/10.1186/s40798-023-00633-0)

## Exemplo sintético de oito semanas

| Semana observada | Evidência disponível | Resultado |
|---|---|---|
| 1 | Sem exposições comparáveis | Manter a prescrição de referência |
| 2 | Duas exposições controladas, 8 repetições com a mesma carga | Propor 9 repetições |
| 3 | Duas exposições controladas, 9 repetições com a mesma carga | Propor 10 repetições |
| 4 | Sessões incompletas e sinais de recuperação baixa | Deload |
| 5 | Retoma declarada pelo praticante | Manter e recolher evidência |
| 6 | Duas exposições controladas, 12 repetições com 50 kg | Propor para revisão 51 kg |
| 7 | As cargas observadas diferem | Manter até obter nova comparação |
| 8 | Sintoma registado como preocupante | Suspender e encaminhar para avaliação |

São cenários de teste e não metas semanais. Não há migração das sessões antigas para exposições, nem inscrição automática de uma nova semana. As [cinco pendências de segurança](training-production-security-backlog.md) continuam abertas.
