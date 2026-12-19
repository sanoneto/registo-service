# Catálogo inteligente de exercícios

## Modelo e contratos

A migração Flyway V5 acrescenta três tabelas no esquema registos. O catálogo exercises conserva o seu conteúdo. A comparação de inventário deve ordenar por ID e incluir ID, nome e referência de vídeo.

| Tabela | Finalidade |
|---|---|
| exercise_catalog_metadata | Um registo por ID estável, estado de revisão, versão optimista, carimbo temporal e metadados tipados em JSONB. |
| exercise_catalog_relation | Relações por ID, com integridade referencial e sem ligações ao próprio exercício. REGRESSION e PROGRESSION indicam o papel do destino face ao exercício de origem. EQUIVALENT representa uma equivalência proposta na origem e não cria automaticamente a aresta inversa. |
| exercise_catalog_change | Histórico cumulativo de propostas e decisões, com actor, data, justificação e fotografia da revisão. |

O catálogo inclui músculos principais e secundários, padrões, planos, equipamento, dificuldade, estabilidade, controlo motor, impacto, lateralidade, contracção, tipo articular, fases OPT, objectivos, experiência, capacidade funcional, restrições e referências. A nomenclatura das fases segue o modelo oficial [NASM OPT](https://www.nasm.org/certified-personal-trainer/the-opt-model). A pertença a uma fase é uma classificação do catálogo e deve ser avaliada para cada exercício por um profissional.

O conjunto de equipamento obrigatório deve estar inteiramente disponível, ou ser substituído por pelo menos um conjunto alternativo completo. A comparação de restrições usa códigos de contexto explícitos. A resposta identifica condições correspondentes sem decidir a elegibilidade clínica do praticante.

## Fluxo administrativo

O contrato /api/v1/planos/exercicios/admin usa JWT verificado e controlo de papel ADMIN. Uma proposta manual ou de IA fica em PROPOSED, mesmo quando substitui uma classificação antes verificada. Uma decisão separada, autenticada e justificada, pode produzir VERIFIED ou REJECTED. Para verificar são exigidos os campos de classificação e pelo menos uma referência. O sistema não verifica automaticamente a qualidade da referência nem invoca um modelo de IA. As propostas produzidas externamente podem ser submetidas como JSON ao endpoint de proposta ou registadas na interface com a origem IA. As credenciais de administrador destinam-se aos revisores autorizados.

Os filtros de auditoria sinalizam nomes normalizados em colisão, referências de vídeo partilhadas, lacunas de metadados e sinais de incompatibilidade com categorias anteriores. São sinais para revisão humana e não removem nem consolidam exercícios.

Os planos existentes mantêm os campos antigos. Em edição, um ID fornecido tem de corresponder ao nome do exercício do catálogo. O percurso legado por nome exacto continua disponível. Um ID recuperado a partir do catálogo acompanha o exercício numa nova gravação. Os metadados não alimentam ainda o motor de pontuação ou a prescrição.

## Reversão

Durante a integração futura, disponibilizar primeiro o gateway que encaminha o JWT nas rotas anteriores de administração, depois o backend com Flyway V5 aplicado e por fim o frontend compatível.

Para reverter o código, utilizar os artefactos anteriores e manter as tabelas aditivas. Os artefactos anteriores continuam a usar o catálogo original. Esta é a via de reversão preferida e preserva propostas, relações e histórico.

Se se decidir retirar o esquema, exportar e validar primeiro as três tabelas novas, incluindo o histórico, em armazenamento autorizado. Com os consumidores desactivados, preparar uma nova migração Flyway compensatória que remova exclusivamente as tabelas de relações, histórico e metadados. Manter V5 e o historial Flyway para que as bases aplicadas permaneçam rastreáveis. A reversão não deve editar nem apagar a tabela exercises.
