# Video Studio · preparação de produção

A funcionalidade fica desligada na compilação normal e sem perfil Spring do Studio. Não ativar antes da validação de armazenamento, cópia, restauro, catálogo e autorização da entrega.

## Serviço de registos

- Construir com commercial-release e o Dockerfile do serviço. A imagem verifica ffprobe. O perfil adicional studio-prod verifica também o executável no arranque. Não incluir studio-dev, local, dev ou test.
- Injetar STUDIO_R2_ACCOUNT_ID, STUDIO_R2_BUCKET, STUDIO_R2_ACCESS_KEY e STUDIO_R2_SECRET_KEY no gestor de segredos do serviço. O endpoint HTTPS usa o identificador da conta e a região auto. Utilizar uma conta com endpoint R2 padrão e um bucket exclusivo privado, sem domínio público, r2.dev, listagem pública ou regras de expiração automáticas. Confirmar no fornecedor a identidade limitada ao bucket e operações de leitura e escrita de objetos. Não conceder administração de conta. A aplicação não cria buckets nem elimina objetos. Não definir estas variáveis no frontend.
- A configuração recusa reutilização do bucket geral, das chaves gerais e do nome de laboratório. A privacidade e as permissões efetivas têm de ser verificadas no fornecedor. O cliente S3 é criado sem escrever no arranque.
- O perfil preserva 10 MiB multipart. A rota de importação aceita também application/octet-stream com Content-Length, 4 bytes de comprimento em big-endian, metadados JSON UTF-8 até 32 KiB e MP4 até 64 MiB. Preservar no proxy os limites das outras rotas. Confirmar o limite de 65 MiB apenas para POST de importação no Gateway e no proxy, espaço temporário e tempo de resposta. Não ativar cache nas rotas de media. Confirmar que X-Studio-Preview é visível ao frontend autorizado quando a API tem outra origem. Não registar comprovativos.
- O comprovativo de pré-visualização pertence ao processo Java que o emite. Com várias réplicas, validar afinidade até à decisão. Um reinício obriga a nova visualização. ADMIN e ESPECIALISTA consultam e importam. Todas as decisões exigem ESPECIALISTA. Preservar a autenticação dos leitores de vídeos ativos.

## Frontend

Ativar VITE_VIDEO_STUDIO_ENABLED=true apenas na compilação de produção autorizada depois de verificar a API. Manter as origens HTTPS aprovadas. Confirmar o menu, a rota /video-studio, o manual e a proteção da revisão. Não usar Vercel Preview para aceder a produção.

## Laboratório e reversão

O laboratório usa studio-dev e LocalStack por omissão. O ensaio real exige STUDIO_ENDPOINT HTTPS, uma identidade DEV separada, credenciais específicas STUDIO_R2_* e o bucket studio-dev-private. O ensaio fica limitado a dados sintéticos e objetos novos. Verificar os IDs e os nomes antes de qualquer ensaio com ficheiros reais.

O Studio não acrescenta migrações. Validar o histórico genuíno de rc39 até V44 e preservar public e proact_release. Não executar repair. Guardar identificadores das versões em execução e cópia cifrada com restauro ensaiado. Para reversão sem referências ativas, repor o frontend e depois a imagem e configuração anteriores. Se existirem referências studio-media ativas, assegurar primeiro a continuidade do leitor e a reversão auditada pelo especialista. Não apagar o diário ou os objetos.


O destino produtivo é studio-prod-private. Para uma conta comum, só definir STUDIO_R2_ALLOW_SHARED_ACCOUNT=true no laboratório após confirmar no fornecedor identidades distintas com acesso exclusivo ao respetivo bucket. O arranque R2 exige acesso ao próprio bucket e HTTP 403 para inventário, bucket geral e bucket do outro ambiente. Uma falha ou 404 impede o arranque. Estes testes complementam a revisão das permissões no fornecedor. LocalStack continua isolado. As importações usam If-None-Match e confirmam o SHA após escrita ou retoma.
