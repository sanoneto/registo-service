# Planos empresariais — atualização de V40 para V43

Validar em cópia isolada. Bloquear se o histórico rc39 não tiver a baseline 39 e V40 válida (2096510569), se houver outro executor ou se o proprietário das vistas divergir. Guardar imagens anteriores, configuração e versão Vercel. Fazer backup PostgreSQL em formato custom e dos papéis em armazenamento protegido. Verificar SHA-256, restaurar em isolamento e comparar subscrições, ofertas, isenções, utilizadores e datas de experiências.

Para atualização não executar open.sql, bootstrap ou baseline. Reutilizar os papéis existentes. Como administrador, na janela exclusiva, conceder temporariamente os privilégios necessários à migração e manter apenas as leituras adicionais do proprietário das vistas.

```sql
BEGIN;
GRANT SELECT (company_id, started_at) ON billing.dashboard_trials TO rc39_views;
GRANT SELECT (company_id) ON billing.dashboard_subscriptions TO rc39_views;
GRANT REFERENCES(id) ON registos.faturas_empresa TO rc39_migrate;
GRANT CREATE ON SCHEMA registos TO rc39_views;
GRANT rc39_views TO rc39_migrate WITH INHERIT TRUE;
GRANT USAGE, CREATE ON SCHEMA registos TO rc39_migrate;
COMMIT;
```

Usar o executor dedicado temporário com autenticação protegida, Flyway 11.7.2, histórico rc39 e SQL versionado. Validar, migrar até 43, validar. Terminar sessão e retirar LOGIN mesmo em falha. Em sucesso aplicar dev39/seal.sql e dev39/check.sql. Em falha interromper e retirar privilégios temporários antes de investigar. Nunca executar repair ou alterar o histórico original.

Publicar Registos, Auth, Gateway e Billing antes da interface. Verificar o administrador, o titular e o segundo gestor, acesso cruzado negado, contagem e expiração. Monitorizar erros HTTP, latência, recusas indevidas, ligações e recursos durante 30 minutos. Em regressão crítica reverter interface e imagens compatíveis em ordem inversa, bloquear novos acessos afetados se necessário. Preservar tabelas e escritas. Nunca restaurar sobre dados ativos.
