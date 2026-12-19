# Protocolos NASM OPT na ProAct

Versão de regras **nasm-opt-proact-v1**. Cada resultado identifica a fase e a versão. As regras destinam-se à validação técnica em ambiente de teste e à revisão profissional. A API de pré-visualização só é registada se training.opt.professional-preview for activado e exige a identidade verificada de especialista. Não grava planos, dados clínicos ou mudanças de fase.

| Fase | Objectivo | Séries | Repetições | Intensidade relativa à variante | Cadência | Descanso após o bloco | Sessões/semana | Preparação observada |
|---|---|---:|---:|---|---|---:|---:|---|
| 1 · Stabilization Endurance | Controlo, estabilidade, resistência, mobilidade e condição geral | 1–3 | 12–20 | 50–70% 1RM | 4–2–1 controlada | 0–90 s | 2–3 | Controlo básico do movimento. Uma adaptação individual pode requerer apoio. |
| 2 · Strength Endurance | Resistência de força e estabilidade | 2–4 pares | 8–12 em cada exercício | Força 70–80% 1RM. Estabilização 50–70% e abaixo da intensidade do primeiro exercício. | 2–0–2 → 4–2–1 | 0–60 s | 2–3 | Controlo sob carga e numa variante mais exigente em estabilidade. |
| 3 · Muscular Development | Desenvolvimento muscular | 3–5 | 6–12 | 75–85% 1RM | 2–0–2 | 60–90 s | 2–4 | Controlo técnico, tolerância a trabalho repetido e recuperação observada. |
| 4 · Maximal Strength | Força máxima | 4–6 | 1–5 | 85–100% 1RM. A 100%, apenas uma repetição por série. | Rápida com controlo | 180–300 s | 2–3 | Técnica com carga elevada e tolerância confirmadas. Variante multiarticular. |
| 5 · Power | Produção rápida de força | 3–5 pares | Força 1–5. Potência 8–10. | Primeiro exercício 85–100% 1RM. Segundo com carga baixa e velocidade elevada observadas. | Rápida com controlo → intenção explosiva | 120–300 s | 2–3 | Técnica sob carga e controlo da produção rápida de força. |

A fase 2 combina força em execução estável com um exercício de padrão e músculos principais semelhantes que exija mais estabilização. A regra admite agachamento seguido de afundo quando partilham músculos principais e a variante cumpre a exigência de estabilidade. A fase 5 combina um exercício pesado multiarticular com um exercício distinto, de padrão e músculos principais semelhantes, executado com velocidade elevada. Nos dois casos, a ordem, a contiguidade e o mesmo número de séries são verificados. O descanso é aplicado após o par.

## Fontes e âmbito das regras

- **NASM oficial.** O modelo e as combinações obrigatórias vêm da página oficial. As séries, repetições, carga e descanso da fase 1 seguem o guia de periodização. A carga das duas variantes da fase 2 vem da publicação sobre superséries. A fase 3 usa o intervalo de 3–5 séries da edição técnica citada. Para a fase 5, a NASM identifica a carga baixa e a velocidade elevada para o segundo exercício sem fornecer nessa página uma percentagem universal de 1RM. [Modelo OPT](https://www.nasm.org/certified-personal-trainer/the-opt-model) · [Periodização](https://www.nasm.org/resource-center/blog/training/periodization-training-simplified-a-strategic-guide) · [Superséries](https://www.nasm.org/content/dam/nasm/docs/nasmlibraries/pdf/supersets-lift-weight-to-lose-weight.pdf#page=1) · [Fases 3 e 4](https://blog.nasm.org/hubfs/Fall%202017%20American%20Fitness%20Magazine.pdf#page=50) · [Variáveis agudas](https://www.nasm.org/resource-center/blog/training/strength-training-for-women)
- **Política ProAct.** Frequências operacionais da matriz, 4–2–1 como representação de cadência lenta na fase 1, cadências e limite de descanso do par na fase 2, intervalos operacionais de séries e descanso da fase 5, verificação de duas observações recentes e regras de transição. Exigir uma repetição a 100% de 1RM é uma restrição de coerência do validador. Estes valores estão sujeitos a revisão profissional prévia à activação.
- **Evidência independente.** ACSM e NSCA servem para avaliar a adequação da dose, o controlo técnico e a recuperação. Não fundamentam, por si, as fases proprietárias. [ACSM 2026](https://pmc.ncbi.nlm.nih.gov/articles/PMC12965823/) · [NSCA, técnica e prescrição](https://www.nsca.com/contentassets/116c55d64e1343d2b264e05aaf158a91/basics_of_strength_and_conditioning_manual.pdf)

## Arquitectura

- ProtocolRegistry centraliza definições imutáveis, versões, doses, fontes e IDs. Um identificador desconhecido ou ausente é recusado na API OPT.
- OptPhasePolicy valida a preparação e a estrutura da semana. A dose e a combinação são verificadas contra a regra do servidor. Cada exercício exige ID e revisão oficial com estado VERIFIED. O serviço lê só as fichas oficiais e aplica as regras de equipamento e restrições condicionais já existentes.
- PhaseTransitionService propõe entrada, manutenção, progressão, regressão, suspensão ou revisão profissional. Usa objectivo, avaliação técnica, capacidade funcional e observações de técnica, tolerância e recuperação. A idade, o peso, a experiência declarada e a contagem de planos não entram na decisão.
- OptProtocolReviewController oferece consulta da matriz, validação e simulação de transições. A restrição de especialista usa a identidade Bearer e a política de acesso existente. A IA não é chamada nem fornece os limites de dose.

O percurso de geração legado continua a funcionar. A pré-visualização recebe as observações introduzidas pelo especialista. Ainda falta ligar as observações a medições e sessões persistidas para o percurso de prescrição e activar a aplicação obrigatória das regras nesse percurso após revisão profissional. O peso relativo e a velocidade devem ser obtidos para a variante concreta. A avaliação não converte uma classificação de catálogo em autorização clínica. A Fase 3 não acrescenta migrações.

A publicação em produção continua condicionada às [cinco pendências de segurança](training-production-security-backlog.md).
