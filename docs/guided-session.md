# Treino guiado v1 — preparação DEV

Só novas prescrições determinísticas compatíveis recebem sessionGuides. Cada fase referencia posições na lista aprovada. Não gerar séries a partir das instruções. O guia não acrescenta exercícios quando apenas há tempo previsto. A retoma usa donePhases na sessão existente, sem persistir o relógio. O acesso continua sujeito à revisão e à validade do plano. Sem migrações.

## Publicação pendente
1. Confirmar revisões e artefactos ativos, backup recuperável e imagens de reversão segundo deployment.md. Conservar pins. Resolver o digest OCI para o ID Docker no destino e obter autorização para o pin, Registo e frontend integrado. As bases locais bbbc505 e f36d9e40 não identificam necessariamente a produção.
2. Promover o Registo primeiro. Validar rede, saúde e leitura de uma prescrição anterior. Só depois promover o frontend na Vercel. Confirmar num plano sintético a soma das fases, a retoma e o histórico. Monitorizar erros e conflitos de revisão.
3. Perante regressão, retirar a interface guiada. Para sessões já iniciadas, usar uma versão compatível que mantenha donePhases ao gravar e fechar. Antes de reverter o Registo ensaiar a leitura de sessionGuides e a retoma com o artefacto anterior em cópia isolada. Se incompatível, manter o leitor atual e desativar apenas a geração em correção autorizada. Nunca apagar campos ou restaurar dados sobre sessões vivas. Revalidar saúde, acessos e histórico.
