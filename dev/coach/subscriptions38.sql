-- Run only against the disposable coach_runtime database; supply the repository query as :query.
BEGIN;
DO $$ BEGIN
 IF current_database() <> 'coach_runtime' OR current_user <> 'dev' THEN RAISE EXCEPTION 'DEV only'; END IF;
END $$;
CREATE TEMP TABLE subjects AS SELECT gen_random_uuid() owner, gen_random_uuid() approver, gen_random_uuid() plan;
INSERT INTO auth.tb_users(id,public_id,username,role,email,password,numero_socio,created_at,updated_at,enabled)
SELECT -38001,owner,'test38','USER','test38@example.invalid','locked','test38',now(),now(),true FROM subjects;
INSERT INTO billing.tb_subscriptions(id,user_public_id,user_email,username,plan_code,module_code,status,current_period_end,
    cancel_at_period_end,created_at,updated_at)
SELECT -38001,owner,'test38@example.invalid','test38','FIT_TEST','PLANOS_TREINOS','ACTIVE',now()+interval '1 day',false,now(),now()
FROM subjects;
INSERT INTO registos.planos(id,nome_aluno,link,estado_plano,estado_pedido,especialista,conta_associada,
    data_create,data_inicio,data_fim,data_update,aprovado_em,versao,aprovado_por,cliente_id,objetivo,deload,semana_ciclo)
SELECT plan,owner::text,'coach38-test','ATIVO','FINALIZADO',approver::text,true,current_date-65,current_date-60,
    current_date+30,current_date,now()-interval '61 days',1,approver,owner,'DEV',false,1 FROM subjects;
CREATE FUNCTION pg_temp.allowed(account uuid, product_code text) RETURNS SETOF uuid LANGUAGE SQL AS $projection$
QUERY38
$projection$;
DO $$
DECLARE u uuid; p uuid;
BEGIN
 SELECT owner,plan INTO u,p FROM subjects;
 IF NOT EXISTS(SELECT 1 FROM pg_temp.allowed(u,'FIT_TEST') x WHERE x=p) THEN RAISE EXCEPTION 'Active'; END IF;
 IF EXISTS(SELECT FROM pg_temp.allowed(u,'OTHER')) THEN RAISE EXCEPTION 'Product'; END IF;
 IF EXISTS(SELECT FROM pg_temp.allowed(gen_random_uuid(),'FIT_TEST')) THEN RAISE EXCEPTION 'Owner'; END IF;
 UPDATE billing.tb_subscriptions SET status='CANCELED' WHERE user_public_id=u;
 IF EXISTS(SELECT FROM pg_temp.allowed(u,'FIT_TEST')) THEN RAISE EXCEPTION 'Canceled'; END IF;
 UPDATE billing.tb_subscriptions SET status='ACTIVE',current_period_end=now()-interval '1 hour' WHERE user_public_id=u;
 IF EXISTS(SELECT FROM pg_temp.allowed(u,'FIT_TEST')) THEN RAISE EXCEPTION 'Expired'; END IF;
 UPDATE billing.tb_subscriptions SET current_period_end=null WHERE user_public_id=u;
 IF EXISTS(SELECT FROM pg_temp.allowed(u,'FIT_TEST')) THEN RAISE EXCEPTION 'Unknown expiry'; END IF;
END $$;
ROLLBACK;
