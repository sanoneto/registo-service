# Cache do catálogo de exercícios

Se o Redis falhar na ligação, o catálogo allExercises:v2 passa a ler diretamente da base durante 30 segundos por instância. Não tenta gravar após a leitura falhada. O pedido seguinte ao intervalo volta a tentar a cache. A invalidação continua ativa. Os restantes caches não usam esta pausa.

A mensagem de ligação indisponível não distingue DNS, rede, autenticação ou serviço indisponível. Antes de promover, verificar em ambiente autorizado a resolução do destino configurado, TCP, resposta autenticada PING e recuperação. Não imprimir credenciais nem abrir portas. A pausa limita o impacto, mas não repara uma indisponibilidade da infraestrutura.

ExerciseCatalogRedisIT exige PROACT_TEST_REDIS=isolated e Redis de teste dedicado. Para um contentor local usar test.redis.host=127.0.0.1 e test.redis.port com a porta publicada. O teste de falha utiliza a porta fechada 1 no mesmo destino. Revisão do manual sem alterações de interface, acesso ou passos do utilizador. Não há alteração ao PDF.
