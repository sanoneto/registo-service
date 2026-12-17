# Consulta de planos antigos (V14)

Aplicar V14 no schema registos antes do novo Registo. O utilizador de execução, distinto do proprietário, precisa apenas de SELECT em registos.legacy_plan_read. Não atribuir escrita por permissões predefinidas. A migração não estabelece associações.

Um administrador regista por plano a conta pública comprovada, o papel (SPECIALIST ou OWNER), o nome antigo, o link exato e a evidência. Não associar por semelhança de nomes nem pelo conteúdo JSON isolado. O papel de especialista continua a ser verificado na sessão. OWNER requer conta associada. Alterar o nome histórico ou o link invalida a correspondência. A autorização não permite alterar, publicar, exportar ou executar. A consulta não modifica os JSON.

Revogar a autorização específica preenchendo revoked_at na linha identificada por plan_id, reader_id e reader_kind, sem eliminar o histórico. Para rollback da aplicação, manter a tabela e repor a versão anterior do serviço e do frontend. Conservar os comprovativos de reconciliação fora de Git.
