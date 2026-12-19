# Evolução do motor de prescrição da ProAct

## Fase 1

O pedido de geração é validado no backend antes de criar a tarefa assíncrona. Um pedido sem corpo mantém a consulta legada. O cliente respeita a resposta assíncrona e consulta o estado até o plano estar disponível.

A triagem incompleta, os sintomas preocupantes, uma condição ou limitação declarada, a necessidade de apoio funcional e os relatórios clínicos encaminham o caso para revisão. A geração automática não recebe esses relatórios. A validação técnica da geração comum não atribui aprovação clínica.

O especialista responsável revê uma alteração através de `PUT /api/v1/training/plan/{planId}/clinical-review`. `POST /api/v1/training/plan/clinical-review` permite registar uma prescrição elaborada por um especialista autenticado. O servidor guarda o profissional, a data e a versão da política no JSON do plano. As alterações posteriores voltam a exigir revisão. Um plano legado mantém a leitura e a exportação e não adquire retrospectivamente uma aprovação nova.

## Requisitos para as fases seguintes

- **Catálogo e seleção.** Guardar perfis de pontuação configuráveis e versionados. Cada versão inclui fatores, pesos, desempates e fonte. Aplicar as exclusões obrigatórias antes de pontuar.
- **Objetivos e fases OPT.** Definir conjuntos de fatores e pesos por objetivo e fase. As comparações usarão perfis fixos com variações controladas de idade, experiência, capacidade funcional, equipamento e tempo disponível.
- **Explicações.** Registar fatores determinantes da seleção de cada exercício e códigos de exclusão para candidatos rejeitados. Mostrar ao utilizador a parte aplicável ao seu plano e disponibilizar a decisão completa para auditoria interna.
- **Validação profissional.** Versionar as fontes científicas e as regras da ProAct. Exigir revisão por um profissional antes de ativar novas regras em produção. Cobrir com casos sintéticos as populações e as decisões de segurança, prescrição e transição.
- **Ordem.** Estes requisitos serão tratados nas fases seguintes, com aprovação separada antes de iniciar a Fase 2.
