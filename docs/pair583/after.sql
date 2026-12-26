select 'PAIR_CHANGES',string_agg(t,',') from pair_test.diffs;
select 'PUSH',count(*),count(*)filter(where pair_test.fp(jsonb_set(dados,'{plan,0,exercises,4,exerciseId}','733',false))=j.before_doc and dados#>>'{plan,0,exercises,4,exerciseId}'='583') from registos.plano_dados d join registos.pair_583_733 j on j.after_doc=pair_test.fp(dados);
select 'ACTIVE',count(*)filter(where not archived),count(*)filter(where archived),count(*)filter(where not archived and name='Seated Dumbbell Shoulder Press') from registos.exercises where id in(583,733);
select 'PAIR_TOTAL',*,(select n from pair_test.clips) from pair_test.totals;

select 'FLY',version,checksum,success from rc39.flyway_schema_history order by installed_rank desc limit 1;
select 'HIST',count(*) from registos.training_previous_version;

