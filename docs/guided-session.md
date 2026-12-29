# Treino guiado em planos anteriores

Na área Treino, abra o dia e inicie o guia quando disponível. As seis fases são aquecimento, mobilidade, preparação específica, treino principal, complementares e retorno à calma. Só aparecem fases com tempo prescrito. Consulte os vídeos e registe apenas as séries apresentadas. A retoma conserva as fases concluídas e os registos, sem guardar a contagem do temporizador.

O guia apenas organiza os dados aprovados. Se o dia não permitir identificar a sequência, a dose e os tempos, mantenha a execução habitual. Alterações à prescrição requerem revisão profissional. A aprovação, a associação, a validade e a autorização de execução continuam obrigatórias.

## Operação do Registo

- O guia gravado em planos novos tem precedência. Nos anteriores, projetar apenas respostas de leitura com prescrição determinística, experiência reconhecida, correspondência de dias e doses, e tempos reconciliáveis. Não consultar versões atuais do catálogo para recalcular doses. Blocos explícitos de aquecimento ou mobilidade sem lateralidade histórica ficam no modo habitual. Não alterar planos, PDF, histórico, Nutrition ou manuais de administração. Não há migração.
- Executar o teste LegacySessionGuideTest em DEV. Antes da produção, seguir deployment.md, reconfirmar a base Training/Nutrition, backup recuperável, imagem anterior e pins. Exigir autorização do ID Docker no destino e da publicação. Usar TRAINING_GUIDED_LEGACY=true apenas na versão autorizada. Manter TRAINING_GUIDED_NEWPLANS e FREE_PILOT. O frontend atual já suporta o contrato v1.
- Reversão funcional na mesma imagem com TRAINING_GUIDED_LEGACY=false. Os dias com sessão ativa do próprio praticante conservam o guia para retoma. A validação continua a reconhecer os marcadores enviados por clientes anteriores. Os planos com guia de origem não mudam. Confirmar saúde, retoma e conclusão. Não repor um binário que rejeite os marcadores de planos antigos nem restaurar dados sobre sessões vivas.
