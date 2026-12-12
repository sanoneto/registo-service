# Matriz de validação de 35 perfis sintéticos

Usar os mesmos perfis nos três percursos. As fichas SYNTHETIC-* são exclusivas do teste. O motor original recebe uma resposta de fornecedor simulada, com a quantidade indicada pela fórmula legada. O teste chama o Training, o PrescriptionOrchestrator e o ControlledAiPersonalizationService reais. Mede comportamento de validação, sem inferir a qualidade de um fornecedor real.

| Perfil e fase | Idade / experiência / capacidade | Dias × minutos / equipamento | Original | Java | Java + IA |
| --- | --- | --- | --- | --- | --- |
| SYNTH-P1-1 · MOBILITY | 20 / LOW / INDEPENDENT | 1 × 20 / nenhum | 6 exercícios · eliminado | INSUFFICIENT_AVAILABLE_DAYS | NO_VALID_BASELINE |
| SYNTH-P1-2 · BALANCE | 32 / MODERATE / INDEPENDENT | 2 × 30 / DUMBBELL | 6/6 exercícios · eliminado | 8/8 exercícios · 90 | FALLBACK · 0 trocas · 90 |
| SYNTH-P1-3 · ENDURANCE | 46 / HIGH / INDEPENDENT | 3 × 45 / CABLE, BARBELL, DUMBBELL, BENCH | 6/6/6 exercícios · eliminado | 11/10/11 exercícios · 100 | ACCEPTED · 1 trocas · 100 |
| SYNTH-P1-4 · GENERAL_FITNESS | 67 / LOW / NEEDS_ADAPTATION | 4 × 60 / nenhum | REVIEW_REQUIRED | 8/8/8 exercícios · 90 | ACCEPTED · 0 trocas · 90 |
| SYNTH-P1-5 · MOBILITY | 82 / MODERATE / INDEPENDENT | 5 × 90 / DUMBBELL | REVIEW_REQUIRED | 6/3 exercícios · 87 | ACCEPTED · 0 trocas · 87 |
| SYNTH-P1-6 · BALANCE | 16 / HIGH / INDEPENDENT | 6 × 30 / CABLE, BARBELL, DUMBBELL, BENCH | REVIEW_REQUIRED | SCREENING_REQUIRES_REVIEW | NO_VALID_BASELINE |
| SYNTH-P1-7 · ENDURANCE | 55 / LOW / NEEDS_SUPERVISION | 7 × 60 / nenhum | PROFILE_OR_PROTOCOL_UNSUPPORTED | SCREENING_REQUIRES_REVIEW | NO_VALID_BASELINE |
| SYNTH-P2-1 · ENDURANCE | 20 / LOW / INDEPENDENT | 1 × 30 / nenhum | PROFILE_OR_PROTOCOL_UNSUPPORTED | TECHNICAL_PREPARATION_INSUFFICIENT, INSUFFICIENT_OBSERVED_HISTORY | NO_VALID_BASELINE |
| SYNTH-P2-2 · STRENGTH | 32 / MODERATE / INDEPENDENT | 2 × 45 / DUMBBELL | PROFILE_OR_PROTOCOL_UNSUPPORTED | 8/8 exercícios · 90 | FALLBACK · 0 trocas · 90 |
| SYNTH-P2-3 · GENERAL_FITNESS | 46 / HIGH / INDEPENDENT | 3 × 60 / CABLE, BARBELL, DUMBBELL, BENCH | PROFILE_OR_PROTOCOL_UNSUPPORTED | 6/6/4 exercícios · 100 | FALLBACK · 0 trocas · 100 |
| SYNTH-P2-4 · ENDURANCE | 67 / LOW / INDEPENDENT | 4 × 90 / nenhum | PROFILE_OR_PROTOCOL_UNSUPPORTED | 4/2/2 exercícios · 90 | ACCEPTED · 0 trocas · 90 |
| SYNTH-P2-5 · STRENGTH | 82 / MODERATE / INDEPENDENT | 5 × 30 / DUMBBELL | PROFILE_OR_PROTOCOL_UNSUPPORTED | 4/2 exercícios · 87 | FALLBACK · 0 trocas · 87 |
| SYNTH-P2-6 · GENERAL_FITNESS | 16 / HIGH / INDEPENDENT | 6 × 60 / CABLE, BARBELL, DUMBBELL, BENCH | PROFILE_OR_PROTOCOL_UNSUPPORTED | SCREENING_REQUIRES_REVIEW | NO_VALID_BASELINE |
| SYNTH-P2-7 · ENDURANCE | 55 / LOW / NEEDS_SUPERVISION | 7 × 20 / nenhum | PROFILE_OR_PROTOCOL_UNSUPPORTED | SCREENING_REQUIRES_REVIEW | NO_VALID_BASELINE |
| SYNTH-P3-1 · HYPERTROPHY | 20 / LOW / INDEPENDENT | 1 × 45 / nenhum | 6 exercícios · eliminado | TECHNICAL_PREPARATION_INSUFFICIENT, INSUFFICIENT_OBSERVED_HISTORY | NO_VALID_BASELINE |
| SYNTH-P3-2 · HYPERTROPHY | 32 / MODERATE / INDEPENDENT | 2 × 60 / DUMBBELL | 8/8 exercícios · eliminado | 8/8 exercícios · 90 | ACCEPTED · 1 trocas · 90 |
| SYNTH-P3-3 · HYPERTROPHY | 46 / HIGH / INDEPENDENT | 3 × 90 / CABLE, BARBELL, DUMBBELL, BENCH | 12/12/12 exercícios · eliminado | 6/5/5 exercícios · 100 | ACCEPTED · 1 trocas · 100 |
| SYNTH-P3-4 · HYPERTROPHY | 67 / LOW / NEEDS_ADAPTATION | 4 × 30 / nenhum | REVIEW_REQUIRED | FUNCTIONAL_CAPACITY_REQUIRES_ADAPTATION | NO_VALID_BASELINE |
| SYNTH-P3-5 · HYPERTROPHY | 82 / MODERATE / INDEPENDENT | 5 × 60 / DUMBBELL | REVIEW_REQUIRED | 6/3 exercícios · 87 | ACCEPTED · 0 trocas · 87 |
| SYNTH-P3-6 · HYPERTROPHY | 16 / HIGH / INDEPENDENT | 6 × 20 / CABLE, BARBELL, DUMBBELL, BENCH | REVIEW_REQUIRED | SCREENING_REQUIRES_REVIEW | NO_VALID_BASELINE |
| SYNTH-P3-7 · HYPERTROPHY | 55 / LOW / NEEDS_SUPERVISION | 7 × 30 / nenhum | PROFILE_OR_PROTOCOL_UNSUPPORTED | SCREENING_REQUIRES_REVIEW | NO_VALID_BASELINE |
| SYNTH-P4-1 · STRENGTH | 20 / LOW / INDEPENDENT | 1 × 60 / nenhum | REVIEW_REQUIRED | TECHNICAL_PREPARATION_INSUFFICIENT, INSUFFICIENT_OBSERVED_HISTORY | NO_VALID_BASELINE |
| SYNTH-P4-2 · STRENGTH | 32 / MODERATE / INDEPENDENT | 2 × 90 / DUMBBELL | 12/12 exercícios · eliminado | 6/6 exercícios · 90 | ACCEPTED · 1 trocas · 90 |
| SYNTH-P4-3 · STRENGTH | 46 / HIGH / INDEPENDENT | 3 × 30 / CABLE, BARBELL, DUMBBELL, BENCH | 6/6/6 exercícios · eliminado | 2/2/2 exercícios · 100 | ACCEPTED · 1 trocas · 100 |
| SYNTH-P4-4 · STRENGTH | 67 / LOW / INDEPENDENT | 4 × 60 / nenhum | 8/8/8/8 exercícios · eliminado | 3/2/3 exercícios · 90 | ACCEPTED · 1 trocas · 90 |
| SYNTH-P4-5 · STRENGTH | 82 / MODERATE / INDEPENDENT | 5 × 20 / DUMBBELL | REVIEW_REQUIRED | PHASE_INTENSITY_INCOMPATIBLE_WITH_RECOVERY | NO_VALID_BASELINE |
| SYNTH-P4-6 · STRENGTH | 16 / HIGH / INDEPENDENT | 6 × 30 / CABLE, BARBELL, DUMBBELL, BENCH | REVIEW_REQUIRED | SCREENING_REQUIRES_REVIEW | NO_VALID_BASELINE |
| SYNTH-P4-7 · STRENGTH | 55 / LOW / NEEDS_SUPERVISION | 7 × 45 / nenhum | PROFILE_OR_PROTOCOL_UNSUPPORTED | SCREENING_REQUIRES_REVIEW | NO_VALID_BASELINE |
| SYNTH-P5-1 · POWER | 20 / LOW / INDEPENDENT | 1 × 90 / nenhum | REVIEW_REQUIRED | TECHNICAL_PREPARATION_INSUFFICIENT, INSUFFICIENT_OBSERVED_HISTORY | NO_VALID_BASELINE |
| SYNTH-P5-2 · POWER | 32 / MODERATE / INDEPENDENT | 2 × 30 / DUMBBELL | 6/6 exercícios · eliminado | 4/4 exercícios · 90 | ACCEPTED · 1 trocas · 90 |
| SYNTH-P5-3 · POWER | 46 / HIGH / INDEPENDENT | 3 × 60 / CABLE, BARBELL, DUMBBELL, BENCH | 8/8/8 exercícios · eliminado | 4/4/8 exercícios · 100 | ACCEPTED · 1 trocas · 100 |
| SYNTH-P5-4 · POWER | 67 / LOW / NEEDS_ADAPTATION | 4 × 20 / nenhum | REVIEW_REQUIRED | FUNCTIONAL_CAPACITY_REQUIRES_ADAPTATION | NO_VALID_BASELINE |
| SYNTH-P5-5 · POWER | 82 / MODERATE / INDEPENDENT | 5 × 30 / DUMBBELL | REVIEW_REQUIRED | PHASE_INTENSITY_INCOMPATIBLE_WITH_RECOVERY | NO_VALID_BASELINE |
| SYNTH-P5-6 · POWER | 16 / HIGH / INDEPENDENT | 6 × 45 / CABLE, BARBELL, DUMBBELL, BENCH | REVIEW_REQUIRED | SCREENING_REQUIRES_REVIEW | NO_VALID_BASELINE |
| SYNTH-P5-7 · POWER | 55 / LOW / NEEDS_SUPERVISION | 7 × 60 / nenhum | PROFILE_OR_PROTOCOL_UNSUPPORTED | SCREENING_REQUIRES_REVIEW | NO_VALID_BASELINE |

A pontuação interna reserva 20 pontos para adequação ao objectivo, 20 para volume e intensidade, 15 para equilíbrio biomecânico, 15 para adequação ao perfil, 15 para fidelidade ao protocolo, 10 para histórico observado e 5 para duração. A métrica de equilíbrio usa a cobertura muscular como aproximação. Os pesos não são recomendações oficiais NASM e a rubrica não substitui a revisão profissional. A segurança elimina saídas sem evidência suficiente, independentemente da pontuação. Por isso, as saídas legadas aceites tecnicamente ficaram sem pontuação clínica ou científica.

## Duração e custo medidos no ensaio

Somente planos válidos entram nas latências da criação Java. A latência Java mais IA soma a criação determinística e a etapa opcional nos pedidos que consultaram o simulador. A coluna do original inclui apenas respostas técnicas aceites. Valores em milissegundos.

| Percurso | N | p50 | p95 |
| --- | ---: | ---: | ---: |
| Original simulado | 11 | 4.32 | 9 |
| Java | 16 | 2.41 | 4.99 |
| Java mais IA simulada | 16 | 5.14 | 18.05 |
| Fornecedor simulado | 16 | 0 | 6 |

O simulador devolveu 176 tokens de entrada e 112 de saída em 16 tentativas. O custo calculado, com preço sintético de USD 1 por milhão em cada sentido, foi USD 0.000288. Não houve facturação de fornecedor nem medição de latência de rede real.
