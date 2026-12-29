-- Flyway transactional bridge V48.1. V49 remains reserved for the global catalogue.
-- Immutable versions retain original IDs. Never infer identity from display text alone.
set local lock_timeout='5s';
lock table registos.exercises,registos.exercise_video_review,registos.plano_dados,registos.exercise_catalog_metadata,registos.exercise_catalog_relation,registos.training_guide_progress,registos.exercise_history in share row exclusive mode;
create table if not exists registos.pair_583_733(
 alias_id bigint primary key check(alias_id=733),canonical_id bigint not null check(canonical_id=583),
 movement text not null, equipment text not null, position_detail text not null,
 evidence text not null, video_sha text not null, prior_name text not null, canonical_name text not null,
 before_doc text not null,after_doc text not null, applied_at timestamptz not null default now());
do $$
declare sha constant text:='bfadf8d59715174fd20af7fe072dd3e04e2727d265a7f1eab65f78afa366174c';
target constant text:='Seated Dumbbell Shoulder Press'; old constant text:='Dumbbell Shoulder Press';
doc jsonb; outdoc jsonb; beforeid text; afterid text; changed integer;
begin
if not exists(select from registos.exercises e where id=583 and not archived and video_url='/api/v1/planos/studio-media/583/'||sha and
(select state from registos.exercise_video_review where exercise_id=583 and reference_hash=md5(trim(e.video_url)) order by id desc limit 1)='CONTENT_VERIFIED')
then raise exception 'video drift';end if;
if exists(select from registos.pair_583_733) then
 if not exists(select from registos.pair_583_733 p join registos.plano_dados d on encode(sha256(convert_to((d.dados)::text,'UTF8')),'hex')=p.after_doc where video_sha=sha and canonical_name=target)
 or not exists(select from registos.exercises where id=583 and name=target and not archived)
 or not exists(select from registos.exercises where id=733 and archived and name='[Alias 733 -> 583]') then raise exception 'pair drift';end if;
 return;
end if;
if (select count(*) from registos.exercises e join registos.exercise_catalog_metadata m on e.id=m.exercise_id
where e.id in (583,733) and encode(sha256(convert_to((jsonb_build_array(e.id,e.name,e.category,e.subcategory,e.clinical_indications,e.equipaments,e.catalog_equipment,e.archived,m.state,m.metadata))::text,'UTF8')),'hex')
=case e.id when 583 then '00d033f30567b75c39238930f07bdbeeb0d71aae2f46411fb3a20539ad4e5efa'
else '81aed191e527871f0f2e02f745334461defe19ff10899bc70e46e7adf03346ae' end)<>2
or exists(select from registos.exercises where id not in(583,733) and regexp_replace(lower(name),'[^a-z0-9]','','g') in(regexp_replace(lower(old),'[^a-z0-9]','','g'),regexp_replace(lower(target),'[^a-z0-9]','','g'),regexp_replace(lower('[Alias 733 -> 583]'),'[^a-z0-9]','','g')))
or exists(select from registos.exercise_catalog_relation where exercise_id in(583,733) or target_exercise_id in(583,733))
or exists(select from registos.exercise_video_review where exercise_id=733)
or exists(select from registos.training_guide_progress where exercise_id::text='733')

or exists(select from registos.exercise_history where exercise_name in(old,target))
or not exists(select from registos.exercises where id=733 and name=target and not archived and video_url='')
or not exists(select from registos.exercises where id=583 and name=old)
then raise exception 'pair identity or dependencies';end if;
select dados into strict doc from registos.plano_dados where dados#>>'{plan,0,exercises,4,exerciseId}'='733'
and dados#>>'{plan,0,exercises,4,name}'=target and jsonb_array_length(dados#>'{plan,0,exercises}')=8
and coalesce(dados#>>'{plan,0,exercises,4,videoUrl}','')='' and dados->'plan'->0::int is not null;
if (select count(*) from registos.plano_dados d cross join lateral jsonb_array_elements(dados->'plan') a cross join lateral jsonb_array_elements(a->'exercises') e where e->>'exerciseId' in('583','733') or (e->>'exerciseId' is not null and e->>'name' in(target,old)))<>1
or jsonb_typeof(doc#>'{plan,0,exercises,4,exerciseId}')<>'number' or (doc->'plan'->0)::text not ilike '%PUSH%' then raise exception 'unexpected plan references';end if;
outdoc=jsonb_set(doc,'{plan,0,exercises,4,exerciseId}','583'::jsonb,false);
beforeid=encode(sha256(convert_to((doc)::text,'UTF8')),'hex');afterid=encode(sha256(convert_to((outdoc)::text,'UTF8')),'hex');
insert into registos.pair_583_733(alias_id,canonical_id,movement,equipment,position_detail,evidence,video_sha,prior_name,canonical_name,before_doc,after_doc)
values(733,583,'Shoulder press','Dumbbells','Seated with back support','Owner declaration Sentinel_2d8e7355bba08191ad1883db4871f177 2026-12-26 02:04:04. Reuse scoped to this pair and SHA only.',sha,old,target,beforeid,afterid);
update registos.exercises set archived=true,name='[Alias 733 -> 583]' where id=733;
update registos.exercises set name=target where id=583;
update registos.plano_dados set dados=outdoc where dados=doc;
get diagnostics changed=row_count;if changed<>1 then raise exception 'row count';end if;
create unique index pair_583_733_identity on registos.exercises ((1))
where not archived and (id in(583,733) or regexp_replace(lower(name),'[^a-z0-9]','','g') in ('dumbbellshoulderpress','seateddumbbellshoulderpress'));
end$$;
