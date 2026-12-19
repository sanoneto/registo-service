# Pendências de segurança antes de produção

Todas as tarefas abaixo estão abertas e são condição para publicação em produção.

| Tarefa | Âmbito | Critério de conclusão |
|---|---|---|
| Autorização de titularidade nos registos legados | /api/registros-treino e operações por ID | Verificar identidade, titularidade e papel no backend nas operações de leitura e escrita. Cobrir terceiros, cabeçalhos não confiáveis e pedidos directos. |
| Autorização de titularidade nos pagamentos de PT | /api/planosPagamento e acesso por número de sócio | Ligar a conta verificada ao sócio e restringir excepções a papéis autorizados. Testar consulta de terceiros, ausência de token e resposta sem dados privados. |
| Resolução segura da titularidade dos planos legados | Titulares gravados por nome de apresentação ou referências antigas | Criar associação auditável para IDs verificados, rever casos ambíguos manualmente e provar que não há acesso indevido após reassociação. |
| Validação do isolamento de rede em ambiente partilhado | Ingresso do gateway, backend e acesso entre serviços | Demonstrar que origens fora da rede autorizada não chegam directamente ao backend e que serviços autorizados usam credenciais verificáveis. |
| Configuração de CI automatizado para backend e gateway | Pull requests para develop e branches de publicação | Executar build, testes unitários, HTTP e PostgreSQL isolado quando aplicável. Configurar checks obrigatórios sem acesso a segredos de produção. |
