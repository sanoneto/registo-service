# Perfil V1 — integração e recuperação

1. Confirmar destino, backup restaurável e V12 validada no esquema registos. O Auth deve ter auth.tb_users e auth.tb_projetos. Verificar os tipos contra Project e UserProfileImage. Bloquear a instalação se houver projetos sem titular, associações divergentes ou uma tabela de imagens incompatível. Não associar por semelhança de nomes.
2. Executar Flyway até 13 com a identidade de migração, separada dos runtimes. Usar proprietário de confiança com os privilégios necessários e sem LOGIN para as funções SECURITY DEFINER sempre que o ambiente o permita. Não dar CREATE nos esquemas a runtimes. Preservar a função de sessão da V12.
3. Na mesma base, executar obrigatoriamente com psql e os nomes reais dos dois papéis distintos
   `psql -X -v ON_ERROR_STOP=1 -v auth_role="$AUTH_ROLE" -v registo_role="$REGISTO_ROLE" -f ops/profile-permissions.sql`
   e verificar os privilégios com `ops/profile-check.sql` e os mesmos parâmetros. Não copiar os nomes do laboratório. Um erro bloqueia a ativação. Não conceder SELECT global em auth ou security.
4. Atualizar primeiro o Gateway para encaminhar o Bearer e depois o Registo. Não ativar o novo Registo atrás de Gateway antigo. O Auth mantém a administração de username e email restrita a ADMIN. Não alterar nomes históricos sem reconciliar referências.
5. Validar GET /api/registos/perfil com dois JWT de teste, incluindo X-User-Id divergente, logout e sessão revogada. Confirmar consulta de projetos, upload e leitura de imagem, PUT administrativo de email e 403 para USER e ESPECIALISTA. Nunca gravar os tokens em evidências.
6. Rollback aplicacional em ordem inversa, mantendo a V13 e os dados. A versão antiga do perfil pode voltar a falhar por depender de nomes e leituras diretas. Nesse caso suspender a rota até corrigir, sem ampliar permissões. Não remover colunas ou tabelas. Restaurar backup apenas mediante incidente confirmado e autorização.
