# ProAct — Operações externas do piloto DEV

Este documento complementa o [plano operacional do piloto](gestao-faturas-piloto-integrado-dev.md). Os comandos estão preparados para execução assistida após aprovação. Confirmar o destino DEV antes de cada operação, manter os workers de e-mail desativados e manter a automatização desligada por empresa. A produção carece de autorização separada.

## R2 fiscal

1. Na conta Cloudflare DEV, verificar o saldo do escalão existente e o nome do bucket. Em **R2 Object Storage → Create bucket**, usar o nome proposto `proact-faturas-fiscais-dev`, selecionar **Specify jurisdiction → European Union** e **Standard** como classe predefinida. Confirmar em Settings que **Public Development URL** está desativado e que não há domínios públicos associados. A região de assinatura é `auto` e o SDK usa o endpoint `https://<account-id>.eu.r2.cloudflarestorage.com`. [Jurisdição](https://developers.cloudflare.com/r2/reference/data-location/) · [Comandos R2](https://developers.cloudflare.com/r2/reference/cli-commands/).
2. Em **Manage R2 API Tokens**, criar um **Account API token** para a aplicação com **Object Read & Write**, limitado por **Apply to specific buckets only** a este bucket. Usar as duas credenciais S3 emitidas. O limite é ao bucket, não ao prefixo. O processo de exportação também remove relatórios temporários órfãos. Reservar os privilégios de administração de lifecycle e de bucket para uma identidade operacional separada. Para backup, usar uma identidade de leitura na origem e outra, separada, no destino. [Credenciais R2](https://developers.cloudflare.com/r2/api/tokens/).
3. Em **Settings → Object lifecycle rules**, listar as regras existentes. Adicionar uma única regra de eliminação `expirar-relatorios` com **prefixo literal `relatorios/`**, ação de apagar após **três dias**, sem transição para Infrequent Access. Este prazo pressupõe a validade aplicacional atual de 24 horas. Rever antes de aumentar essa validade. Confirmar que não existe regra de eliminação global ou aplicável ao prefixo de uma empresa. [Ciclo de vida R2](https://developers.cloudflare.com/r2/buckets/object-lifecycles/).
4. As chaves dos originais começam pelo UUID da empresa. Se a política aprovada pedir retenção imutável, aplicar lock apenas aos prefixos `<uuid-empresa>/` selecionados ou no destino independente de backup. O lock global também abrange relatórios e impediria a respetiva expiração. Selecionar retenção e titular da chave de restauro antes de ativar. [Bucket locks R2](https://developers.cloudflare.com/r2/buckets/bucket-locks/).
5. Preparar um destino independente em jurisdição equivalente, acesso separado, retenção/versionamento ou lock próprio e cópia diária dos originais e manifesto. Usar o manifesto para copiar apenas chaves de originais referenciadas e verificadas. Registar o instante de corte da cópia PostgreSQL e o intervalo de objetos capturado. A cópia não propaga eliminações da origem. Conservar as chaves de recuperação fora da aplicação. Fixar RPO/RTO com o responsável pelo arquivo, antes de produção.

Comandos equivalentes, a executar só depois de aprovar criação e custo. Usar um binário Wrangler previamente aprovado e autenticado na conta DEV. A segunda linha mutável requer a confirmação manual do prefixo literal.

```bash
BUCKET=proact-faturas-fiscais-dev
wrangler r2 bucket create "$BUCKET" --jurisdiction eu --storage-class Standard
wrangler r2 bucket info "$BUCKET" --jurisdiction eu --json
wrangler r2 bucket dev-url get "$BUCKET" --jurisdiction eu
wrangler r2 bucket domain list "$BUCKET" --jurisdiction eu
wrangler r2 bucket lifecycle add "$BUCKET" expirar-relatorios 'relatorios/' --expire-days 3 --jurisdiction eu
wrangler r2 bucket lifecycle list "$BUCKET" --jurisdiction eu
wrangler r2 bucket lock list "$BUCKET" --jurisdiction eu
```

O ensaio DEV importa um PDF e uma fotografia sintéticos pela aplicação e conserva localmente o manifesto com identificador, chave, tamanho e SHA-256. A partir de uma conta autorizada, descarregar o original por URL assinada e comparar a cópia byte a byte e pelo hash. Repetir com uma segunda empresa e um pedido anónimo e confirmar a recusa. Testar reabertura após o TTL de 120 segundos, revogar o convite e confirmar que já não podem ser emitidos URLs. Um URL emitido antes da revogação continua válido até ao seu termo. Carregar também um relatório sintético e confirmar que a regra só elimina o objeto em `relatorios/`. Para recovery, descarregar do destino independente e verificar o manifesto num espaço isolado antes de autorizar qualquer recuperação da origem. No ensaio de backups, usar ficheiros sintéticos e tokens DEV. O papel é conservado até o responsável validar os requisitos legais de arquivo.

## Variáveis operacionais no Coolify

Configurar pela área **Environment Variables**, separar DEV e PROD e marcar os valores confidenciais como segredos de runtime. A tabela complementa o [inventário de variáveis da fase de preparação](gestao-faturas-piloto-integrado-dev.md). O URL público Vite pode ser disponibilizado no build. Credenciais nunca são argumentos de build, ficheiros versionados ou variáveis `VITE_*`. [Configuração Coolify](https://coolify.io/docs/applications/configuration/overview).

| Serviço | Variáveis |
| --- | --- |
| registo-horas-service · arquivo | `FATURAS_R2_ENABLED=false`, `FATURAS_R2_ACCOUNT_ID`, `FATURAS_R2_BUCKET`, `FATURAS_R2_ACCESS_KEY`, `FATURAS_R2_SECRET_KEY`, `FATURAS_R2_URL_SEGUNDOS=120` |
| registo-horas-service · fluxo | `FATURAS_ENVIOS_WORKER_ENABLED=false`, `FATURAS_EXPORTACOES_ENABLED=false`, `FATURAS_URL_PORTAL`, `FATURAS_CHAVE_TOKENS`, `FATURAS_EMAIL_CHAVE_INTERNA`, `FATURAS_LIMITES_EXECUTAVEL_OCR=tesseract`, `FATURAS_LIMITES_IDIOMA_OCR=por`, `JWT_SECRET`, `PORT=8083` |
| email-service | `FATURAS_EMAIL_WORKER_ENABLED=false`, `FATURAS_EMAIL_CHAVE_INTERNA`, `FATURAS_RESEND_WEBHOOK_SEGREDO`, `RESEND_API_KEY`, `EMAIL_FROM`, `URI_REGISTO_HORAS`, `PORT=8082` |
| Gateway | `JWT_SECRET`, `URI_AUTH_SERVICE`, `URI_REGISTO_HORAS`, `URI_MAIL_SERVICE`, `PORT=8085`, `MANAGEMENT_PORT=8086` e configuração `app.security.cors.allowed-origins` apenas com origens DEV |
| auth-service, apenas na rotação | `JWT_SECRET`. Para a chave do Cofre, fornecer `vault.secret-key` explicitamente pela variável protegida `SPRING_APPLICATION_JSON`, se o ambiente ainda usar a dependência de fallback. Confirmar perfil e propriedades efetivas em DEV |
| frontend | `VITE_API_URL` público e SPA com fallback para `/contabilista` |
| PostgreSQL e RabbitMQ existentes | `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `SPRING_RABBITMQ_HOST`, `SPRING_RABBITMQ_PORT`, `SPRING_RABBITMQ_USERNAME`, `SPRING_RABBITMQ_PASSWORD`, conforme o serviço |

## Rotação de credenciais

**Resend.** Uma chave foi removida do YAML na revisão anterior. Este ensaio encontrou também material Resend ainda versionado em `email-service/secretKeys.env` e substituiu-o por uma referência sem valores. Considerar o histórico copiado potencialmente exposto. Identificar as chaves na consola pelos identificadores, rótulos, ambiente e atividade, sem transcrever valores. Preparar uma chave DEV com acesso de envio, limitada ao domínio DEV verificado quando suportado, e carregá-la em `RESEND_API_KEY` no serviço de e-mail. Preservar a distinção do segredo independente de assinatura em `FATURAS_RESEND_WEBHOOK_SEGREDO`. Validar um envio autorizado para a caixa de ensaio e confirmar o evento assinado. Depois de confirmar o âmbito e obter aprovação de revogação, retirar as chaves históricas no prestador e verificar uso residual. Se encontrar dependências partilhadas DEV/PROD, preparar a separação de domínios/chaves antes da revogação. [Gestão de chaves Resend](https://resend.com/docs/api-reference/api-keys/create-api-key) · [Autenticação de webhooks](https://resend.com/docs/webhooks/verify-webhooks-requests).

**JWT.** O auth-service assina tokens; o gateway e o registo-horas-service verificam tokens. Os consumidores que delegam sessão/identidade podem observar logout ou invalidação, mesmo sem configurar a chave. O frontend usa os tokens, sem material de assinatura. O portal usa provas próprias em `FATURAS_CHAVE_TOKENS` e o canal do e-mail usa outra chave em `FATURAS_EMAIL_CHAVE_INTERNA`. Estas credenciais não são alteradas pela rotação JWT.

1. Inventariar o perfil ativo, TTL efetivo, sessões, dependências e o segredo do Cofre. O auth-service pode derivar a chave do Cofre de `jwt.secret` quando `vault.secret-key` falta. Fixar explicitamente, no gestor de segredos, a chave que cifra os dados atuais do Cofre, confirmar a leitura de um item sintético já cifrado e ensaiar o restauro. Se a chave de cifra antiga também estiver comprometida, aprovar um procedimento próprio de recifragem com backup e validação. A rotação JWT sozinha não recifra dados.
2. Em DEV, gerar nova chave aleatória para a assinatura, compatível com o algoritmo e independente das chaves dos restantes serviços. Guardá-la no gestor de segredos e aprovisioná-la coordenadamente nos três serviços. O contrato atual tem uma chave ativa. Programar uma janela de reautenticação e fechar tráfego na transição. Coordenar aplicação da chave no auth-service e nos verificadores antes de abrir o gateway. Esta operação de auth-service é uma janela separada e não altera a ordem de deploy da aplicação de faturas.
3. Testar login, novo token nas rotas do gateway e dos registos, rejeição do token anterior e refresh/reauth, isolamento, e leitura de um item do Cofre que já existia. Inspecionar contadores de 401 e 403. Para falha operacional, restaurar a configuração anterior apenas se a chave anterior for segura. Havendo suspeita de compromisso, manter o acesso restrito, recuperar uma configuração segura com uma chave nova e invalidar/reemitir sessões.

O histórico também apresentou indicadores AWS, Google, Telegram e credenciais de infraestrutura. Classificar as contas e o ambiente de cada indicador sem testar valores, confirmar o estado com os responsáveis e preparar rotações autónomas. A limpeza do ficheiro atual preserva a história Git. Uma eventual reescrita do histórico é uma operação explícita separada, com coordenação com quem mantém clones e forks.

## Hetzner, Coolify e verificações de saúde

Os ensaios mediram os limites DEV locais, 1 vCPU e 1 240 MiB para registos, 790 MiB para e-mail e 810 MiB para gateway. Validar o nó e os contentores reais antes de reutilizar estes valores. A aplicação de registos usa a porta 8083, o e-mail 8082 e o gateway 8085 com gestão separada em 8086. Confirmar o Dockerfile de origem, digest de imagem e limites definidos em **Configuration → Resource Limits** no Coolify. Manter um OCR, uma exportação e um consumidor de e-mail por processo no piloto inicial. [Limites Coolify](https://coolify.io/docs/applications/configuration/resource-limits) · [Health checks Coolify](https://coolify.io/docs/applications/configuration/health-checks).

No contexto Hetzner DEV aprovado e numa sessão SSH autorizada, usar apenas consultas de estado. Confirmar os nomes dos contentores antes de preencher os argumentos. Evitar `docker inspect` sem formato porque pode mostrar as variáveis secretas.

```bash
hcloud server describe "$HETZNER_DEV_SERVER" -o json \
  | jq '{status, server_type: .server_type.name, datacenter: .datacenter.name}'

nproc
free -m
df -h / /var/lib/docker
uptime
docker ps --format '{{.Names}} {{.Image}} {{.Status}}'
docker stats --no-stream --format '{{.Name}} {{.CPUPerc}} {{.MemUsage}} {{.PIDs}}'
docker inspect --format 'imagem={{.Image}} memoria={{.HostConfig.Memory}} cpu={{.HostConfig.NanoCpus}} oom={{.State.OOMKilled}} reinicios={{.RestartCount}}' "$DEV_REGISTOS" "$DEV_EMAIL" "$DEV_GATEWAY"
docker exec "$DEV_REGISTOS" tesseract --version
docker exec "$DEV_REGISTOS" tesseract --list-langs
docker exec "$DEV_REGISTOS" sh -c 'test -x /usr/bin/prlimit'
```

No Coolify, configurar checks internos `GET /actuator/health` nas portas 8083 e 8082, e o check de gestão separado em 8086 para o gateway. Usar timeout de 5 s, intervalo de 15 s, 5 tentativas e margem inicial de 60 s. Se o proxy encaminhar apenas através da porta 8085, comprovar a rota funcional por essa porta além do check de gestão. Validar `GET /contabilista` no frontend, as origens CORS e a recusa de rotas privadas através do gateway. A monitorização não precisa de expor Actuator publicamente.

Nas verificações HTTP pela rede privada do DEV, usar os endereços internos confirmados no inventário de rede do Coolify. Cada check deve devolver estado UP. A página do portal precisa de devolver 200 pelo frontend DEV.

~~~bash
curl -fsS --max-time 5 "http://$REGISTOS_DEV_IP:8083/actuator/health" | jq -e '.status == "UP"'
curl -fsS --max-time 5 "http://$EMAIL_DEV_IP:8082/actuator/health" | jq -e '.status == "UP"'
curl -fsS --max-time 5 "http://$GATEWAY_DEV_IP:8086/actuator/health" | jq -e '.status == "UP"'
curl -fsS --max-time 5 -o /dev/null -w '%{http_code}\n' "$FRONTEND_DEV_URL/contabilista"
~~~

## PostgreSQL, backup e validação de restauro

1. Confirmar a instância, o esquema e a role de leitura. Usar [flyway-dev-leitura.sql](flyway-dev-leitura.sql) para localizar a tabela Flyway e listar versão, checksum, estado e ordem, sem consultar dados pessoais ou executar escritas.
2. Rever V9 (empresas e membros), V10 (faturas e arquivo), V11 (exportações) e V12 (envios e outbox). Confrontar as migrações já aplicadas com os ficheiros do commit autorizado e executar `Flyway validate` primeiro numa cópia. Parar se houver versões inesperadas, falhas ou divergências de checksum. Não usar `baseline`, `repair` ou `clean` para resolver diferenças em DEV.
3. Preparar um backup custom PostgreSQL com encriptação do destino e acessos individuais. O exemplo usa serviços PostgreSQL previamente configurados e credenciais injetadas no ambiente, mantendo o segredo fora dos comandos. Se a base for partilhada e incluir outros dados, confirmar previamente o âmbito do backup. Criar uma base de restauro vazia e isolada, com credenciais próprias, antes de executar a última linha mutável.

```bash
PGSERVICE=proact_dev_read psql -X -f docs/flyway-dev-leitura.sql

umask 077
backup="proact-dev-$(date -u +%Y%m%dT%H%M%SZ).dump"
PGSERVICE=proact_dev_backup pg_dump --format=custom --file="$backup"
sha256sum "$backup" > "$backup.sha256"
sha256sum --check "$backup.sha256"
pg_restore --list "$backup" >/dev/null

PGSERVICE=proact_dev_restore_lab pg_restore --exit-on-error --no-owner --no-acl --dbname='service=proact_dev_restore_lab' "$backup"
PGSERVICE=proact_dev_restore_lab psql -X -f docs/flyway-dev-leitura.sql
```

Comparar as versões Flyway, contagens por empresa, relações entre faturas e originais e SHA-256 amostrais. `--no-owner --no-acl` é para a base laboratorial. Verificar os grants e papéis em separado para uma recuperação real. Registar o intervalo entre a cópia da base e o manifesto do arquivo, testar um restauro documental, confirmar RPO/RTO e guardar os artefactos num destino aprovado. [pg_dump](https://www.postgresql.org/docs/15/app-pgdump.html) · [pg_restore](https://www.postgresql.org/docs/15/app-pgrestore.html).

Se o histórico e o restauro passarem, preparar o migrador para a janela autorizada. Os nomes de serviço JDBC e os segredos do migrador são fornecidos pelo ambiente de execução, sem argumentos com credenciais. A validação prévia tolera apenas migrações pendentes. Se V9–V12 já constarem como aplicadas com sucesso e checksums compatíveis, não há migrações novas nesta janela.

~~~bash
export FLYWAY_LOCATIONS="filesystem:src/main/resources/db/migration"
export FLYWAY_SCHEMAS="$DEV_FLYWAY_SCHEMA"
export FLYWAY_DEFAULT_SCHEMA="$DEV_FLYWAY_SCHEMA"
flyway info
flyway -ignoreMigrationPatterns='*:pending' validate
# Executar após aprovação da migração controlada em DEV.
flyway -target=12 migrate
flyway validate
~~~

## Deployment e rollback

Ordem autorizável em DEV: **1. Migrações Flyway controladas → 2. registo-horas-service → 3. email-service → 4. gateway-service → 5. frontend**. Usar os commits aprovados, os digests registados e um único migrador. Para o frontend usar horasestagio como raiz, Node compatível com Vite 7, yarn install --frozen-lockfile e npm run build. A confirmação de alinhamento dos lockfiles abrangeu também npm ci --dry-run --legacy-peer-deps. Os mapas de código produzidos no ensaio para inventário de dependências são artefactos locais e não integram a publicação. Manter os workers de envio desligados até passar a verificação de saúde e a revisão do prestador. Manter a automatização por empresa desativada, incluindo no teste manual inicial.

Preparar antes da execução os digests anteriores, snapshot e restaurabilidade, mapeamento de portas e critérios de reversão. Se falhar uma migração, interromper a janela e preservar o histórico. Se falhar o software, suspender novas publicações, qualificar reservas em curso e repor imagens compatíveis com o esquema aditivo. Preservar o histórico do Flyway, a outbox e os originais. Qualquer tentativa sem confirmação exige reconciliação com o prestador antes de reenviar. Um restauro de base implica aprovar a perda potencial de escritas posteriores ao backup e reconciliar os objetos existentes que pertençam a transações posteriores.

## Operações sujeitas a aprovação

- Acesso ao Hetzner e Coolify reais, à base DEV partilhada e às contas Resend/Cloudflare caso sejam necessárias credenciais.
- Criação de buckets e tokens, ativação ou alteração de regras, custo do backup independente, teste com Resend real, alteração de variáveis DEV e revogação ou rotação em qualquer ambiente ativo.
- Aplicação de migrações à base partilhada, publicação dos commits, deploy e eventual comutação/restauro. A validação de produção pressupõe análise dos riscos residuais, autorização separada e validação física do piloto.
