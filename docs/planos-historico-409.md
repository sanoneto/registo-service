# Eliminação de planos com histórico

O pedido de eliminação conserva a autorização e o bloqueio do plano. Se existir prova de leitura histórica, ativa ou revogada, o serviço responde HTTP 409 e mantém o plano e a prova. Não remover a referência nem utilizar eliminação em cascata. Não há migração.

Revisão do manual de Planos em DEV. A operação já era bloqueada pela base de dados. A alteração explicita a recusa na API e mantém os ecrãs, os fluxos de utilização e o acesso aos manuais. Não requer novas capturas ou PDF.

Validação em PostgreSQL 17 descartável com dados sintéticos. Usar uma instância vazia por execução de TrainingPlanPostgresIT, pois as tabelas auxiliares de autorização persistem entre ensaios.
