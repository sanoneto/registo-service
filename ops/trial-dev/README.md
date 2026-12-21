# Experiências de 15 dias

O candidato de DEV usa o frontend de feat/module-help-dev, billing-service e registo-horas-service de release/catalogo-379. O guia Perfil d3fa3337242c inclui dias, validade e acesso. Manter a versão 9ad739adf814 para reversão. Os procedimentos administrativos não mudaram e os recursos privados continuam separados.

## Seleção do histórico

Antes da publicação, comparar versões, nomes e checksums em registos.flyway_schema_history com o artefacto. Não executar repair, clean ou alterar o histórico.

- No ramo de catálogo, manter V36__expired_module_trials.sql. Na variante que já aplicou V36__training_access_notice.sql, conservar essa V36 e usar V37__expired_module_trials.sql. Não instalar as duas V36 na mesma localização.
- A pasta legacy contém as quatro migrações já aplicadas na base histórica de Horas em DEV. Incluir como localização Flyway adicional apenas quando o histórico contém precisamente essas quatro versões e os checksums coincidem. Não aplicar a bases de outra linhagem.
- Na cópia de DEV foi necessário completar V15–V18 e V31–V35 fora de ordem. A autorização e o ensaio aplicam-se exclusivamente a DEV. Verificar as pendências efetivas do destino antes da publicação.
- Verificar os parâmetros stripe.dashboards.enabled e faturas.subscricoes.enabled, VAPID, preços de teste e permissões das vistas de faturação. As experiências gratuitas não dependem de checkout.

## Reversão

Guardar os artefactos anteriores, cópia PostgreSQL e permissões do destino antes da execução. Validar o restauro numa base distinta. Comparar titulares, início, fim, histórico, ofertas, membros, subscrições e decisões de acesso. Publicar as vistas antes dos serviços e o frontend por último. Para reverter, suspender novas ativações, reativar o frontend e os serviços anteriores e conservar tabelas, vistas e histórico. Reconciliar operações posteriores ao backup antes de qualquer troca de base. Nunca carregar dados de DEV em produção.
