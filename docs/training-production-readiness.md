# Validação integral e preparação para produção

## Decisão

O motor novo permanece desactivado por omissão e com utilização experimental. A aprovação técnica desta branch não constitui validação científica, clínica ou autorização para publicar. O percurso normal e o experimental têm fronteiras diferentes e ainda não existe uma transacção que transforme uma pré-visualização tipada numa prescrição revista e publicada.

## Auditoria dos percursos

| Componente | Percurso actual | Resultado |
| --- | --- | --- |
| Perfil e triagem | ProfileValidationService e ClinicalEligibilityService no legado. Readiness e OptPhasePolicy no percurso experimental. | O frontend legado não recolhe todos os elementos de preparação observada necessários ao OPT. O percurso experimental recebe contexto de um profissional. |
| Catálogo | ExerciseMetadataService e catálogo por ID. ExerciseEligibilityFilter selecciona revisões VERIFIED actuais. | O legado usa o dicionário e os nomes ou IDs de catálogo. É possível uma validação técnica legada com exercícios sem revisão profissional. |
| Protocolo | ProtocolRegistry e OptPhasePolicy no novo motor. TrainingProtocol e TrainingPromptBuilder no legado. | O legado não implementa a Fase 2 estruturada nem valida superséries com a mesma política. A Fase 3 tem uma escolha operacional mais estreita de séries, documentada na matriz OPT. |
| Seleção, dose, volume e duração | ExerciseRanker, WeeklyPrescriptionPlanner, SessionDurationCalculator e MuscleVolumeCalculator no novo motor. | O legado usa a fórmula fixa de quantidade e aceita exercícios após validações técnicas distintas. O novo motor pode devolver insuficiência. |
| Histórico, progressão e recuperação | TrainingHistoryService e TrainingProgressionService para o registo estruturado. | O histórico anterior continua legível mas está fora da progressão sem dose e revisão verificáveis. Corrigido também o deload periódico remanescente em Training.java. |
| Personalização | AiPersonalizationController depois de o PrescriptionOrchestrator validar a referência. | A personalização é opcional. O mesmo validador revê a saída e o fallback. A quota SQL persiste entre instâncias. |
| Edição, persistência e publicação | TrainingValidator, TrainingExecutionService, PlanoStorage e TrainingExecutionAuthorization no percurso clínico existente. | Os controlos clínicos de revisão, publicação e titularidade permanecem. A ponte transaccional para doses tipadas, histórico e revisão do catálogo continua por implementar. |
| Execução | TrainingExecutionAuthorization exige titular, conteúdo válido e, em planos clínicos, revisão e publicação. | Uma decisão de pré-visualização não aprova a execução. O percurso antigo, por si, continua sem demonstrar conformidade integral com o motor novo. |

O risco central é confundir validação técnica legada com conformidade integral. Na matriz, todas as saídas legadas aceites tecnicamente ficaram eliminadas por essa razão. Activar a revisão experimental sem fechar essa diferença deixaria dois níveis de validação acessíveis. [Matriz NASM](nasm-opt-protocols.md) · [NASM OPT](https://www.nasm.org/certified-personal-trainer/the-opt-model) · [ACSM](https://pubmed.ncbi.nlm.nih.gov/41843416/)

## Matriz científica, catálogo e evidência

- A matriz compara 35 perfis nos três percursos com fornecedores simulados. Abrange os cinco protocolos, 1–7 dias, 20–90 minutos, experiência de baixa a alta, idades de 16 a 82, sedentarismo, capacidade reduzida, restrições simuladas e equipamento variado. As medidas são uma avaliação estrutural interna com segurança eliminatória. [Matriz](training-readiness-matrix.md) · [Exemplos completos](training-readiness-example-plans.json)
- A fila profissional contém 60 IDs prioritários e os 14 grupos de vídeo partilhado. As categorias são hipóteses de cobertura. Faltam decisões assinadas e confirmação efectiva dos movimentos. Os testes usam fichas explicitamente sintéticas. [Fila e auditoria de referências](training-readiness-catalog.md)
- Os limites de volume, pesos de classificação, recuperação, duração e avaliação são experimentais. A adequação para idosos, pessoas com baixa capacidade funcional e situações clínicas exige revisão profissional. O enquadramento ACSM citado tem âmbito de adultos saudáveis. [ACSM](https://pubmed.ncbi.nlm.nih.gov/41843416/)

## Segurança e quota

| Pendência | Alteração ou evidência | Condição em falta |
| --- | --- | --- |
| Registos legados | Bearer verificado no backend e encaminhado pelo gateway. Listagem limitada ao número de sócio actual. Mutações com saldos, pagamentos ou envio de comprovativos exigem administração activa. | Validar a transição funcional de equipas PT e a política futura de delegação. Uma conta revogada é negada imediatamente nestas rotas. |
| Pagamentos PT | Consulta por número de sócio ligado à conta activa. Número ambíguo bloqueado. Terceiros e números inexistentes têm a mesma resposta para membros. | Confirmar qualidade do registo de sócios em ambiente partilhado. |
| Planos legados | O nome de apresentação ou JSON histórico deixa de provar titularidade. A reconciliação usa uma conta activa e regista o evento de associação. | Rever manualmente contas antigas ambíguas e validar a correspondência dos registos reais. A compatibilidade de contas já ligadas por nome de utilizador mantém-se sujeita à identidade exacta. |
| Isolamento entre serviços | Teste local com serviços reais e PostgreSQL descartável ligado a loopback. Backend rejeita cabeçalhos sem Bearer nas rotas de treino e pagamento. | Validar ingresso, ACL, firewall e comunicação interna num ambiente partilhado autorizado. Loopback não prova isolamento de uma instalação partilhada. |
| CI backend e gateway | Workflows de verificação com permissões de leitura e PostgreSQL efémero no backend. Os testes de catálogo de 453 IDs correm no ensaio local separado, sem copiar inventário para CI. | Confirmar execução do GitHub Actions e tornar os checks obrigatórios em develop antes da publicação. |

A migração V9 adiciona uma quota por dia UTC, global e por conta. A transacção reserva primeiro a linha global e depois a da conta. Uma recusa reverte ambas. PostgreSQL mantém o orçamento após reinício e coordena as instâncias. SHA-256 evita guardar o identificador da conta em texto na tabela. O teste de concorrência abre duas sessões de base de dados, e o teste de reinício fecha e reconstrói o SessionFactory. O orçamento é uma reserva conservadora. O custo do simulador não é uma factura. [Contrato da IA](controlled-ai-personalization.md)

## Activação gradual

1. Manter as opções experimentais desactivadas e exigir os checks de integração. Validar o isolamento e a revogação em ambiente partilhado, com contas sintéticas e auditoria de chamadas.
2. Resolver a associação de planos legados e validar a manutenção dos percursos administrativos PT. Validar a fila do catálogo por profissionais, com revisão rastreável de exercícios e vídeo.
3. Definir o contrato de promoção de uma pré-visualização tipada para persistência e publicação, com nova validação na transacção de escrita. Demonstrar que o legado não consegue publicar sob a política nova sem a cumprir.
4. Em ambiente isolado, activar pilotos por profissional, primeiro só o motor determinístico e depois a IA. Medir lacunas, duração, segurança, rejeições, latência e custos observados. Fazer a validação desktop e móvel pedida, incluindo Safari em iPhone físico.
5. Articular aprovação profissional, segurança e autorização de publicação. A fase actual não acciona essa operação.

## Rollback

Desactivar as flags experimentais. Conservar V8 e V9 para não perder observações e reservas. Conservar a verificação de Bearer nas duas pontas e sincronizar a mudança do gateway com o backend. A ordem recomendada para as rotas é gateway primeiro, que passa a preservar o token, e backend depois, que o exige. Numa reversão, desactivar a pré-visualização antes de recuar o código e manter o fecho nas rotas privadas. Não reintroduzir o acesso por cabeçalhos sem autenticação verificada. Uma remoção de tabelas exige exportação autorizada e migração compensatória aditiva no histórico Flyway.

## Resultados de validação

| Ensaio | Resultado |
| --- | --- |
| Regressão da Fase 6 depois do squash em develop | 97 testes e build backend concluídos. |
| Backend da Fase 7 | 100 testes e build, incluindo PostgreSQL isolado, persistência de quota, concorrência, segurança e matriz. |
| Gateway | 14 testes e build. |
| Frontend | 44 testes, build e um teste adicional de contrato dos estados serializados por Java. |
| Serviços reais e PostgreSQL isolado | Login, JWT, titularidade e revogação por ambas as rotas, recusa de cabeçalhos sem token, pré-visualização e justificação, revisão, publicação, execução e registo de séries, histórico estruturado e pré-visualização de progressão. |
| Validação por completar | Percurso tipado integrado com persistência e publicação, regeneração e substituição completas, Safari em iPhone físico e isolamento em rede partilhada. |

O ensaio integrado encontrou SQLSTATE 25006 na leitura do histórico. A leitura deixou de pedir um bloqueio de linha reservado ao percurso de escrita. O mesmo ensaio passou depois da correção.
