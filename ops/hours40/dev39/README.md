# RC39 • candidato exclusivo de DEV isolado

Sem autorização de adoção. A linha da PoC é rc39.flyway_schema_history com baseline explícita 39, versão alvo 40 e PostgreSQL 17.12. O pacote não contém dump nem credenciais. O histórico public e proact_release é imutável. Não utilizar os comandos da antiga linha hours39 ou o diretório da PoC anterior.

## Segurança e execução

O processo de migração rc39_migrate não é uma conta da aplicação. Durante a janela sem clientes herda rc39_views, recebe CREATE em registos e controla apenas o seu histórico. No fecho perde essa associação e CREATE e fica NOLOGIN. O proprietário das duas vistas é rc39_views, sem LOGIN, sem CREATE permanente e sem escrita nas tabelas de origem. A aplicação consulta cada vista pelo respetivo papel. Não dar as permissões seguintes aos serviços. SQL completo em [open.sql](open.sql), [seal.sql](seal.sql) e [revoke-proposal.sql](revoke-proposal.sql).

| Coluna adicional | Necessidade na V40 |
|---|---|
| auth.user_allowed_modules.user_id | Associar a autorização à conta em auth.tb_users. |
| auth.user_allowed_modules.module_name | Reconhecer a oferta do módulo e variantes abrangidas. |
| billing.tb_subscriptions.user_public_id | Correlacionar a subscrição com o titular da experiência. |
| billing.tb_subscriptions.module_code | Identificar o benefício legado e as coberturas de suite. |
| billing.tb_subscriptions.plan_code | Resolver o plano quando module_code é vazio ou nulo. |
| billing.tb_subscriptions.status | Distinguir TRIALING de ACTIVE e preservar acesso pago. |
| billing.tb_subscriptions.current_period_end | Determinar a expiração do período legado. |

O proprietário dedicado também precisa das colunas já acessíveis ao proprietário anterior em tb_users, dashboard_trials, dashboard_subscriptions e faturas_empresa. Não herda os direitos gerais de pa_horas_ddl. A transferência da vista empresarial exige um administrador de laboratório. O REVOKE das sete colunas isolado quebra a leitura, pelo que só é admissível após reversão das dependências.

## Instalação e atualização

1. Em PowerShell 7.4+ e Docker Desktop local, fixar os digests dos scripts, verificar SHA-256 do backup CMS cifrado, testar restauro em PostgreSQL isolado sem rede e tmpfs, com papéis NOLOGIN. Não fornecer ligações externas. A imagem e os identificadores de esquema estão fixados nos scripts. Nunca usar um destino partilhado. Guardar o dump completo, os papéis, as ACL e as versões atuais dos serviços.
2. Executar ./test-guard.ps1 e ./test-fresh.ps1 com as imagens PostgreSQL e Flyway fixadas no workflow. Para uma instalação limpa, executar ./bootstrap.ps1 -TargetId $destinoVazio com o ID completo de um PostgreSQL DEV isolado vazio em RAM. V39.schema.sql contém apenas DDL, sem dados, segredos ou criação de utilizadores. SHA-256 E5C5C83CCE34763E1D782C1642FDF48270B0F96BDF1E7B0501451ECD16256291 em UTF-8 LF. O bootstrap cria papéis NOLOGIN e não requer backups. Carregar apenas dados sintéticos após os controlos. A referência nunca é um backup de dados.
3. Para atualização executar ./lab.ps1 -Mode upgrade -Container $cloneV39 num restauro distinto. Recusar qualquer histórico, estrutura, permissões ou vista divergentes. Não adaptar esta rotina ao DEV com V36 experimental. A instalação só aceita uma execução inicial. Reinícios normais não invocam Flyway. Validar com check.sql e comparar hashes dos dois históricos. Resultado esperado para a estrutura final, excluindo rc39, EDCD217DC9302AC0DABC35977F2FC25954CA4F8564725EE97DF40BB2D90743D8.
4. Apenas o candidato DEV usa o workflow flyway-dev39.yml. Antes de qualquer adoção exigir aprovação da revisão, check obrigatório da branch e exclusão mútua em todas as pipelines. Executar ./compose-check.ps1 -BaseFile $composeDev no pré-arranque e usar a mesma sobreposição coolify.dev.yml. Validar também ./guard.ps1 -Runtime $nome por serviço na rede interna rc39-lab. A configuração de exemplo fixture.yml não é publicável. Proibir variáveis que permitam DDL, outro executor ou alteração da linha. Não montar SQL nos serviços. Validar o Compose real, rotas e configurações efetivas no Coolify antes de ativar. A validação estática não controla pipelines ou contas externas.
5. Se ocorrer falha, isolar o clone e não o reutilizar. Em caso de interrupção brusca verificar NOLOGIN e a revogação de CREATE. Restaurar o backup integral anterior numa nova instância isolada, comparar as assinaturas V39 e o histórico e testar as imagens anteriores. Não restaurar apenas dados por existirem dependências circulares. Para uma transição futura com escritas, exigir reconciliação e recuperação temporal previamente ensaiadas. Não apagar nem editar linhas Flyway.
6. Depois de aprovação futura, cada nova migração exige revisão da lista permitida, novo manifesto, abertura temporária de privilégios mínimos e ensaios de atualização, instalação e rollback. Não repetir a baseline. Nunca incorporar as V41 sintéticas da PoC.

## Recuperação histórica

Manter a procura de V1__verificar_legado_producao.sql separada desta linha. Investigar apenas novos digests GHCR ou backups externos antes indisponíveis, com leitura do pacote e read:packages. Validar a proveniência e o checksum 104023604 com Flyway 11.7.2. Se recuperada, comparar as estratégias em clones separados. Nunca misturar localizações nem alterar checksums. Nenhuma operação de produção está prevista.

## Gateway e reversão

Fixar o gateway por digest sha256:55246b041b8e70eb0b70b0d60ffc428b9560295e98481396e8a391fee5c5981f (0e9f4ce004ed). Comparar o hash do JAR com o manifesto do candidato. Não usar a versão DEV 679653e sem a rota de empresas. Validar JWT, listagem, acesso aos membros, revogação e isolamento. Se falhar, suspender a promoção e manter o gateway fiscal verificado. Nunca contornar o gateway.

O candidato não inclui credenciais nem imagens de reversão de produção. Para reverter uma base com dados, utilizar o backup integral anterior e papéis verificados, nunca V39.schema.sql. Parar novos pedidos, reconciliar escritas posteriores, restaurar em base separada e exigir equivalência dos históricos e dos dados antes de qualquer troca. Em DEV descartar apenas a instância temporária. Voltar ao pacote anterior não deve reativar a antiga linha Flyway.
