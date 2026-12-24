-- psql -X -v ON_ERROR_STOP=1 -v especialista=... -v cliente=... -f diagnostico.sql
BEGIN READ ONLY;
SET LOCAL statement_timeout = '5s';
WITH contas AS (
    SELECT e.public_id AS especialista_id, u.public_id AS cliente_id,
           e.username AS especialista, u.username AS cliente, u.created_at
    FROM auth.tb_users e CROSS JOIN auth.tb_users u
    WHERE e.enabled AND u.enabled AND e.role='ESPECIALISTA' AND u.role IN ('USER','ESTAGIARIO')
      AND e.username=:'especialista' AND u.username=:'cliente'
      AND (SELECT count(*) FROM auth.tb_users WHERE lower(username)=lower(:'cliente'))=1
      AND (SELECT count(*) FROM auth.tb_users WHERE lower(username)=lower(:'especialista'))=1
)
SELECT p.id, c.especialista_id, c.cliente_id,
       p.especialista=c.especialista_id::text AS titular_por_uuid,
       p.nome_aluno=c.cliente_id::text AS cliente_por_uuid,
       p.conta_associada, p.aluno_temp_id IS NOT NULL AS temporario,
       c.created_at::date<=p.data_create AS conta_preexistente,
       p.estado_pedido, p.estado_plano, p.data_inicio, p.data_fim,
       a.access_state, a.valid_until,
       d.dados#>>'{clinicalReview,reviewer}'=c.especialista_id::text AS revisor_confere,
       EXISTS (SELECT 1 FROM registos.training_prescription_assignment s
               WHERE s.specialist_id=c.especialista_id AND s.practitioner_id=c.cliente_id
                 AND s.granted_at<=now() AND s.revoked_at IS NULL) AS atribuicao_ativa,
       to_jsonb(p)->>'cliente_id' AS cliente_confirmado,
       to_jsonb(p)->>'aprovado_em' AS aprovado_em, to_jsonb(p)->>'aprovado_por' AS aprovado_por
FROM contas c JOIN registos.planos p ON p.especialista IN (c.especialista,c.especialista_id::text)
LEFT JOIN registos.plano_dados d ON p.link=d.link
LEFT JOIN billing.training_access a ON p.id=a.plan_id
WHERE lower(trim(p.nome_aluno)) IN (lower(c.cliente),c.cliente_id::text)
    OR p.aluno_temp_id=c.cliente_id::text OR to_jsonb(p)->>'cliente_id'=c.cliente_id::text
ORDER BY p.data_create DESC;
ROLLBACK;
