# Coach 3.8.2 · DEV isolado · promoção bloqueada

## Migrações e privilégios
PostgreSQL 17 e Flyway 11.7.2. Esquemas sintéticos pré-criados incluindo as dependências billing e Training. História de ensaio consolidada em registos até V48 com scripts das séries hours39, hours40 e budget44. Não misturar o V37 de aprovação de outra linha com hours39 (aprovação V45 aqui), nem a experiência V36 de trials com avisos (trials V40), nem orçamento 39.1 com V44.
V48.1 interrompida por video drift no exercício 583. Exigir catálogo certificado e históricos originais public/proact_release/rc39, incluindo validações V49 e aprovações históricas V54. V50 reservada para compensação. Sem repair ou edição de checksums. Numa cópia separada com baseline rc39 50, V51/52/53/55/56 aplicadas. Isto não certifica a cadeia contínua.

Após V56, criar pa_coach_lookup NOLOGIN sem memberships e executar permissions382.sql como administrador de migrações em DEV antes de ligar o produto. Substitui a consulta de subscriptions38.sql. O runtime pa_horas_backend pode executar a função, sem CREATE em coach_local, INSERT em adult ou UPDATE em privacy_event. Não atribuir privilégios de migração à aplicação. O titular vem da identidade autenticada. Prova e direitos lidos de novo sem cache. Expiração simulada em transação deixou 0 planos para A e 1 para B.

## Carga sintética
1 000 titulares FIT_TEST, PostgreSQL local com cinco ligações persistentes, pgbench -M prepared -j2 -c5. Tráfego periódico durante 10 s por patamar com titular aleatório, antes de limitar o proprietário da função. Rajada depois dessa limitação com burst382.pgbench, -D iteration=0 -t N/5 e um titular por operação. Duração da rajada calculada a partir do débito, sem abertura de ligações.

|Clientes|Pedidos/s alvo|Operações|Média ms|Rajada s|
|---:|---:|---:|---:|---:|
|50|10|102|7,48|0,17|
|100|20|195|7,25|0,30|
|500|100|1042|6,95|1,25|
|1000|200|2008|8,98|1,72|

Zero erros SQL. Sem HTTP, JWT, carga paralela ou garantia de capacidade em produção. Uma consulta de elegibilidade por ciclo, espera ativa 5 s em vez de 1 s, inativa 30 s, suspensa em separadores ocultos. O backend verifica cada pedido e volta a verificar antes de entregar o resumo. A interface pode demorar um ciclo mais a latência a refletir a perda.

## Condições e reversão
Confirmar SHA e imagem efetivos, históricos Flyway e permissões antes de qualquer promoção. O último sucesso GitHub FrontEnd a595a2e4 é ancestral da base mas não confirma o alias público. SSH recusado e Vercel 403. Apenas DEV.
Após desbloqueio e autorização separada, usar grupos internos por direito existente, depois 5%, 25%, 100%, pelo menos 24 h por etapa. Sem segmentação fiável, não ampliar. Medir p95 HTTP, 403/5xx, espera Hikari, ligações ativas, CPU PostgreSQL e última purga sem identificar contas. Parar perante acesso indevido, atraso de purga superior a dois ciclos, timeout do pool, 5xx >1% ou p95 >1 s por 5 min.
Desligar local.enabled do Coach (coach.local.enabled=false) e VITE_COACH_LOCAL, mantendo perfil dev, coach-dev isolado, privacidade e agendamento horário. Verificar DELETE e expiração. Preservar V56 e registos, sem restaurar consentimentos antigos. Reverter binários apenas com rota de retirada e purga independentes asseguradas. Não remover a função com consumidores ativos.
