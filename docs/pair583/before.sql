-- Disposable, network-isolated clone only. All fixture data synthetic.
create schema pair_test;
insert into registos.training_previous_version(client_id,plan_id,command_id,actor,plan_record,content)
select gen_random_uuid(),gen_random_uuid(),gen_random_uuid(),gen_random_uuid(),
'{"estadoPedido":"FINALIZADO","estadoPlano":"ATIVO","semanaCiclo":2}'::jsonb,
jsonb_build_object('plan',jsonb_build_array(jsonb_build_object('day','PUSH','exercises',jsonb_build_array(
jsonb_build_object('name','Seated Dumbbell Shoulder Press','sets','4','reps','8-10','exerciseId',733,'weight','15 kg'),
jsonb_build_object('name','Seated Dumbbell Shoulder Press','sets','3','reps','10','videoUrl','/api/v1/planos/studio-media/583/bfadf8d59715174fd20af7fe072dd3e04e2727d265a7f1eab65f78afa366174c'),
jsonb_build_object('name','Shoulder Press','sets','2','reps','8')))));
create function pair_test.fp(jsonb) returns text language sql immutable as $$select encode(sha256(convert_to($1::text,'UTF8')),'hex')$$;
create function pair_test.snap() returns table(t text,h text) language plpgsql as $$
declare r record;
begin
for r in select tablename from pg_tables where schemaname='registos' loop
return query execute format('select %L::text, pair_test.fp(coalesce(jsonb_agg(f order by f),''[]''::jsonb)) from (select pair_test.fp(to_jsonb(x)) f from registos.%I x)s',r.tablename,r.tablename);
end loop;
end$$;
create table pair_test.baseline as select * from pair_test.snap();
create table pair_test.originals as select id,pair_test.fp(to_jsonb(e)) whole,pair_test.fp(to_jsonb(e)-'name') rest, video_url from registos.exercises e;
create view pair_test.diffs as select t from pair_test.snap() s full join pair_test.baseline b using(t) where s.h is distinct from b.h;
create view pair_test.clips as select count(*) n from registos.exercises e full join pair_test.originals o using(id) where o.video_url is distinct from e.video_url;
create view pair_test.totals as select count(*) plans,count(aprovado_em) approvals,(select count(*) from registos.training_right) rights,(select count(*) from registos.exercise_history) history from registos.planos;
select 'BEFORE',* from pair_test.totals;

