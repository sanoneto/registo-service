begin;
lock table registos.exercises,registos.plano_dados in share row exclusive mode;
drop index registos.pair_583_733_identity;
do $$
declare j registos.pair_583_733;doc jsonb;
begin
select * into strict j from registos.pair_583_733;
select dados into strict doc from registos.plano_dados where encode(sha256(convert_to((dados)::text,'UTF8')),'hex')=j.after_doc;
if encode(sha256(convert_to((jsonb_set(doc,'{plan,0,exercises,4,exerciseId}','733',false))::text,'UTF8')),'hex')<>j.before_doc
or not exists(select from registos.exercises where id=583 and name=j.canonical_name and not archived and video_url='/api/v1/planos/studio-media/583/'||j.video_sha)
or not exists(select from registos.exercises where id=733 and archived and name='[Alias 733 -> 583]' and video_url='')
then raise exception 'rollback drift';end if;
update registos.plano_dados set dados=jsonb_set(doc,'{plan,0,exercises,4,exerciseId}','733',false) where dados=doc;
update registos.exercises set name=j.prior_name where id=583;
update registos.exercises set name=j.canonical_name,archived=false where id=733;
end$$;
drop table registos.pair_583_733;
commit;
