// Run from the isolated DEV validation directory with the original input snapshots.
import fs from 'node:fs'
const read=f=>fs.readFileSync(f,'utf8'),write=(f,x)=>fs.writeFileSync(f,x)
let cards=Object.values(JSON.parse(read('../editor-live/catalog786/cards.json'))),inputs=JSON.parse(read("sim/inputs.json")),base=JSON.parse(read('sim/sets.json'))[0].ids;let rest=cards.filter(x=>!inputs.slice(26).some(y=>y.id===x.id)),lines=n=>read('../editor-live/catalog786/'+n+'.jsonl').trim().split(/\r?\n/).map(x=>JSON.parse(x)),props=lines('proposals'),dev=lines('dev'),tech=JSON.parse(read('be/src/main/resources/catalog-technical-v1.json')),ev=JSON.parse(read('be/src/main/resources/catalog-evidence-v1.json'));
// Proposed classifications for professional review only. No generated prescriptions.
const changes={
14:['CARRY,ANTI_LATERAL_FLEXION','OBLIQUES,FOREARMS','GLUTEALS,ERECTOR_SPINAE,TRAPEZIUS','DUMBBELL','MODERATE','MODERATE','LOW','ASYMMETRIC','MULTI_JOINT','ISOMETRIC,CONCENTRIC,ECCENTRIC','GENERAL_FITNESS,BALANCE','FRONTAL,SAGITTAL','1,2','Distinguir a preensão do trabalho do tronco. Kettlebell como alternativa a validar, sem codificar o quadrado lombar como outro músculo.'],
18:['LOCOMOTION','QUADRICEPS,GLUTEALS,CALVES','ADDUCTORS,HAMSTRINGS','SEM MATERIAL','HIGH','HIGH','HIGH','ALTERNATING','MULTI_JOINT','CONCENTRIC,ECCENTRIC','POWER,BALANCE','FRONTAL','5','Confirmar gémeos como principais, travagem lateral e observação individual. Não usar como agachamento.'],
24:['HINGE','GLUTEALS,DELTOIDS,TRAPEZIUS','QUADRICEPS,HAMSTRINGS,FOREARMS','KETTLEBELL','HIGH','HIGH','HIGH','UNILATERAL','MULTI_JOINT','CONCENTRIC,ECCENTRIC','POWER,STRENGTH','SAGITTAL','5','Confirmar trapézio e retirar a equivalência automática a puxada vertical. Exigir prova individual da variante.'],
85:['BALANCE','GLUTEALS,CALVES','QUADRICEPS,TIBIALIS_ANTERIOR','SEM MATERIAL','HIGH','MODERATE','LOW','UNILATERAL','MULTI_JOINT','ISOMETRIC','BALANCE','FRONTAL','1','Conservar dificuldade intermédia e apoio fixo próximo. Não assumir assistência. Confirmar se a fase 2 é aplicável.'],
120:['ANTI_ROTATION,ROTATION','GLUTEALS,ABDOMINALS','OBLIQUES,DELTOIDS','SEM MATERIAL','MODERATE','HIGH','LOW','ALTERNATING','MULTI_JOINT','ISOMETRIC,CONCENTRIC,ECCENTRIC','GENERAL_FITNESS,BALANCE','SAGITTAL,TRANSVERSE','1','Tapete opcional a confirmar. Não substituir multífidos por eretores. Esta rotação não equivale a controlo isométrico puro.'],
315:['ISOLATION','RHOMBOIDS,TRAPEZIUS','DELTOIDS','SEM MATERIAL','LOW','LOW','LOW','BILATERAL','SINGLE_JOINT','CONCENTRIC,ECCENTRIC','GENERAL_FITNESS','TRANSVERSE','1,2','Preparação escapular. Não atribuir remada completa.'],
305:['SQUAT','QUADRICEPS,GLUTEALS','ABDOMINALS','SEM MATERIAL','MODERATE','MODERATE','LOW','BILATERAL','MULTI_JOINT','ISOMETRIC','MOBILITY','SAGITTAL','1,2','Manter a pausa isométrica. Sem equivalência a carga de força dinâmica.'],
59:['HORIZONTAL_PULL','DELTOIDS,TRAPEZIUS,ROTATOR_CUFF','RHOMBOIDS','CABLE','MODERATE','MODERATE','LOW','BILATERAL','MULTI_JOINT','CONCENTRIC,ECCENTRIC','ENDURANCE,GENERAL_FITNESS','TRANSVERSE','2,3','Exige corda na polia. Confirmar o padrão, sem equivalência automática à remada.'],
627228994:['VERTICAL_PULL','LATISSIMUS_DORSI','BICEPS','SEM MATERIAL','MODERATE','MODERATE','LOW','UNILATERAL','MULTI_JOINT','CONCENTRIC,ECCENTRIC','GENERAL_FITNESS','FRONTAL','2,3','Resistência manual sem percentagem de carga validada. Não usar para 1RM.'],
627228995:['HORIZONTAL_PULL','LATISSIMUS_DORSI,RHOMBOIDS,TRAPEZIUS','BICEPS','RESISTANCE_BAND','LOW','MODERATE','LOW','BILATERAL','MULTI_JOINT','CONCENTRIC,ECCENTRIC','GENERAL_FITNESS,ENDURANCE','TRANSVERSE','2,3','Confirmar apoio, fixação do elástico e dose.'],
627228996:['VERTICAL_PULL','LATISSIMUS_DORSI','BICEPS','RESISTANCE_BAND','MODERATE','MODERATE','LOW','UNILATERAL','MULTI_JOINT','CONCENTRIC,ECCENTRIC','GENERAL_FITNESS,ENDURANCE','FRONTAL','2,3','Exige ancoragem alta e controlo da bacia. Confirmar antes da utilização.'],
319:['MOBILITY','POR DEFINIR','POR DEFINIR','SEM MATERIAL','MODERATE','MODERATE','LOW','ALTERNATING','MULTI_JOINT','CONCENTRIC,ECCENTRIC','MOBILITY','TRANSVERSE','1','Mobilidade complementar. Os rotadores da anca não dispõem de código próprio. Rever a classificação sem inventar sinónimos.'],
200:['LOCOMOTION','QUADRICEPS,GLUTEALS','POR DEFINIR','BIKE','LOW','LOW','LOW','ALTERNATING','MULTI_JOINT','CONCENTRIC','ENDURANCE','SAGITTAL','1,2,3','Só para bicicleta estacionária. Rever equipamento, tolerância observada e recuperação. Complemento FITT-VP sem garantia de perda de peso.'],
23:['POR DEFINIR','DELTOIDS,ABDOMINALS,GLUTEALS','POR DEFINIR','MEDICINE_BALL','HIGH','HIGH','HIGH','BILATERAL','MULTI_JOINT','CONCENTRIC,ECCENTRIC','POWER','SAGITTAL','5','Slam ao chão. Não mapear a pressão horizontal nem à puxada vertical. Confirmar padrão representável e travagem.'],
627228997:['HINGE','GLUTEALS,HAMSTRINGS','ERECTOR_SPINAE,ABDOMINALS','POR DEFINIR','LOW','MODERATE','LOW','BILATERAL','MULTI_JOINT','CONCENTRIC,ECCENTRIC','GENERAL_FITNESS','SAGITTAL','1','Bastão e parede não têm código. Preparação técnica, sem sobrecarga.'],
627228998:['VERTICAL_PULL','LATISSIMUS_DORSI','BICEPS,TRAPEZIUS','RESISTANCE_BAND','LOW','MODERATE','LOW','BILATERAL','MULTI_JOINT','CONCENTRIC,ECCENTRIC','GENERAL_FITNESS,ENDURANCE','FRONTAL','1','Confirmar cadeira e ancoragem alta. Esses requisitos não estão garantidos pelo código do elástico.'],
627228999:['POR DEFINIR','QUADRICEPS,GLUTEALS','HAMSTRINGS,ERECTOR_SPINAE,ABDOMINALS,FOREARMS','POR DEFINIR','MODERATE','HIGH','LOW','BILATERAL','MULTI_JOINT','CONCENTRIC,ECCENTRIC','STRENGTH','SAGITTAL','4','Barra hexagonal de pegas altas sem código próprio. Confirmar o padrão dominante. Não contar dois padrões por defeito.'],
627229000:['HORIZONTAL_PUSH','PECTORALS,TRICEPS','DELTOIDS','MEDICINE_BALL','LOW','HIGH','LOW','BILATERAL','MULTI_JOINT','CONCENTRIC','POWER','TRANSVERSE','5','Passe horizontal sentado. Validar zona de lançamento, par de força e observação da variante rápida.']
}
const extra=[
['Single-Leg Abdominal Press with Foot Support','No chão, de costas e com um pé apoiado, eleve o outro joelho. Pressione a mão contra o joelho do mesmo lado sem deslocar a perna nem arquear a lombar. Respire normalmente, alivie a pressão e alterne.','Peso corporal','Abdominais e oblíquos','https://www.mayoclinic.org/healthy-lifestyle/fitness/in-depth/core-strength/art-20546851',['ANTI_EXTENSION','ABDOMINALS,OBLIQUES','POR DEFINIR','SEM MATERIAL','LOW','MODERATE','LOW','UNILATERAL','MULTI_JOINT','ISOMETRIC','GENERAL_FITNESS,BALANCE','SAGITTAL','1','Ao contrário de 422 e 446, um pé permanece apoiado. Confirmar posição da anca, respiração e tolerância ao esforço isométrico. Não estender automaticamente a fases de carga.']],
['Wall Press-Up','De frente para uma parede estável, apoie as mãos à altura do peito. Mantendo o corpo alinhado, dobre os cotovelos, aproxime o tronco e empurre a parede para regressar.','Parede estável','Peitorais e tricípites','https://www.nhs.uk/live-well/exercise/strength-exercises/',['HORIZONTAL_PUSH','PECTORALS,TRICEPS','DELTOIDS','POR DEFINIR','LOW','LOW','LOW','BILATERAL','MULTI_JOINT','CONCENTRIC,ECCENTRIC','GENERAL_FITNESS,ENDURANCE','TRANSVERSE','1','Regressão vertical de 0 e 627228796. Confirmar se deve ser só uma variante da flexão inclinada. Verificar superfície e tolerância dos punhos.']],
['Seated Resistance Band Shoulder Press','Sentado numa cadeira estável, fixe o centro do elástico sob os pés. Parta com as mãos junto dos ombros. Estenda os braços acima da cabeça apenas no percurso controlado e regresse sem perder tensão.','Elástico e cadeira estável','Deltoides e tricípites','https://versusarthritis.org/media/plxdtzeu/versus-arthritis-resistance-band-exercise-sheet-upper-body-1.pdf#page=2',['VERTICAL_PUSH','DELTOIDS,TRICEPS','TRAPEZIUS','RESISTANCE_BAND','LOW','MODERATE','LOW','BILATERAL','MULTI_JOINT','CONCENTRIC,ECCENTRIC','GENERAL_FITNESS,ENDURANCE','FRONTAL','1','Ao contrário do ID 57, utiliza resistência elástica. Confirmar cadeira, integridade da faixa e tolerância à elevação dos braços.']]
]
const live=JSON.parse(read('review30/identities.json')),approved=JSON.parse(read('review30/resolved.json')),partial=JSON.parse(read('sim/normalizados560.json')),prev=JSON.parse(read('sim/review30-input.json'))
const first=read('sim/review30-result.csv').trim().split(/\r?\n/).map(x=>x.split(';'))
if(first.length!==120||cards.length!==786||approved.length!==30)throw Error('wrong snapshot')
const phases=['STABILIZATION_ENDURANCE','STRENGTH_ENDURANCE','MUSCULAR_DEVELOPMENT','MAXIMAL_STRENGTH','POWER'],levels=['LOW','MODERATE','HIGH'],unknown='POR DEFINIR'
const labels=['Padrões','Músculos principais','Músculos secundários','Equipamento','Estabilidade','Controlo motor','Impacto','Lateralidade','Articulação','Contrações','Objetivos','Planos anatómicos','Fases OPT','Dificuldade','Experiência','Capacidade funcional','Restrições clínicas','Condições técnicas']
const choices=Object.fromEntries([4,5,6,7,8,13].map(i=>[labels[i],[unknown,...(i===7?['BILATERAL','ALTERNATING','ASYMMETRIC','UNILATERAL']:i===8?['SINGLE_JOINT','MULTI_JOINT']:levels)]]))
const group=new Map(),items=[],ids=new Set()
function append(c,i){
const x=c.id,old=approved.find(a=>a.id===x),src=old?.document.fields||{},db=live.find(a=>a.id===x),draft=partial.find(a=>a.id===x),ed=draft?.editorial||{},m=inputs.find(y=>y.id===x)?.metadata??draft?.raw??{},z=c.fields
if(!c.extra&&!old&&prev.some(a=>a.id===x))return
if(old&&!changes[x])return
const name=z['Nome inglês'],hint=changes[x]??c.extra
const fmt=(a,b)=>a?.length?a.join(','):b||unknown
let dl=m.difficulty??ed.difficulty??unknown
if(x===85)dl='MODERATE'
if(x>=627228997&&x<=627229000)dl=x<627228999?'LOW':'HIGH'
if(c.extra)dl='LOW'
let opt=m.optPhases??ed.optPhases??[]
let values=hint?hint.slice(0,13):[fmt(m.patterns??ed.patterns),fmt(m.primaryMuscles??ed.primaryMuscles),fmt(m.secondaryMuscles??ed.secondaryMuscles),fmt(m.equipment??ed.equipment,z.Equipamento==='Peso corporal'?'SEM MATERIAL':unknown),m.stabilityDemand,m.motorControlDemand,m.impact,m.laterality,m.articulation,fmt(m.contractions),fmt(m.goals),fmt(m.planes),fmt(opt.map(p=>phases.indexOf(p)+1))]
let advice=hint?.[13]||'Validar a variante e confirmar as exigências de equipamento, dose e técnica antes da utilização.'
const pair={327:'Controlo isométrico de anti-rotação. Confirmar posição, resistência e lateralidade.',627228829:'Verificar participação direta dos isquiotibiais. Não inferir pelo nome.',627228775:'Rever a categoria da extensão da anca e o trabalho direto dos isquiotibiais.',422:'Comparar com 446. Não confundir pressão bilateral com a variante com um pé apoiado.',446:'Comparar com 422 antes de integrar.',371:'Confirmar pausa e lateralidade. Não alterar os músculos principais para preencher a lacuna.',275:'Confirmar intenção rápida e compatibilidade com pressão vertical de força. Exige observação da variante.',190:'Avaliar par com 49 sem inferir a fase 5 do agachamento lento.',223:'Rever elegibilidade para força máxima e tração horizontal com preparação individual.',375:'Verificar adequação à pressão vertical em força máxima, sem extensão automática.',627228710:'Confirmar se há resistência quantificável e amplitude adequada para tração vertical.',174:'Verificar regressão apoiada da remada antes de propor nível inicial.',43:'Rever regulação da máquina e amplitude antes de propor tração vertical para iniciantes.'}
if(pair[x])advice=pair[x]
let issues=old?old.document.task:''
let severity=hint||pair[x]?'P1':'P2'
if(!hint&&ed.phaseText?.startsWith('Preparação complementar'))advice='Mobilidade complementar. Não equivale a trabalho de força. Rever função e objetivo.'
let restrictions=m.restrictions?.length?m.restrictions.map(r=>r.conditionCode+' '+r.action+' '+r.rationale).join('\n'):unknown
values.push(dl,fmt(m.experience,dl),fmt(m.functionalCapacity),restrictions,advice)
values=values.map(v=>v||unknown)
let flags=values.flatMap((v,i)=>v===unknown?[labels[i]]:[])
const [p,main,,kit]=values,phase=values[12].split(',').map(v=>phases[Number(v)-1]),core=/ANTI_EXTENSION|ANTI_ROTATION|ANTI_LATERAL_FLEXION/.test(p)&&/OBLIQUES|ABDOMINALS/.test(main),keys=[...p.split(','),...(main.includes('HAMSTRINGS')?['DIRECT_HAMSTRINGS']:[])]
let matched=first.filter(([ph,g,l,k,st,gap,r])=>{
 if(st==='FULL'||!phase.includes(ph)||levels.indexOf(l)<levels.indexOf(dl)||dl===unknown||kit===unknown)return false
 if(k!=='3'&&kit!=='SEM MATERIAL'&&!kit.split(',').every(t=>[[],['MAT','RESISTANCE_BAND'],['DUMBBELL','BENCH']][+k].includes(t)))return false
 if(r.endsWith('CORE'))return core
 if(r.includes('OBSERVATION'))return false
 if(r.endsWith('FOR_GOAL'))return values[10].split(',').includes(g)
 return keys.some(t=>r.split(':')[1]?.split(',').includes(t))
})
let count=matched.length
if(!hint&&!pair[x]&&!count)severity='P3'
let category=old?'01 · Revisão técnica':c.extra?'02 · Variantes novas':pair[x]?'03 · Lacunas prioritárias':phase.includes('POWER')?'04 · Potência':core?'05 · Tronco':count?'06 · Padrões e pares':'07 · Alternativas'
let key=name.toLowerCase().replace(/[^a-z0-9]/g,'')
if(!group.has(key))group.set(key,[])
group.get(key).push(x)
let evidence=[old?'Parecer editorial original preservado · '+old.item+' v'+old.revision:c.extra?'Variante por confirmar, sem ID nem vídeo.':'Proposta editorial existente · '+c.batch,
'Origem · '+z.Equipamento+' · '+z.Dificuldade+' · '+z['NASM OPT'],z['Execução técnica'],'Principais · '+z.Principais,'Secundários · '+(z['Secundários e estabilizadores']||'por confirmar'),z.Precauções,z['Contraindicações absolutas'],issues,
'Campos por definir · '+(flags.join(', ')||'nenhum vazio, confirmar codificação'),
'Separe códigos por vírgula. Exemplo de capacidade · INDEPENDENT. Fases de 1 a 5. Restrições · condição, ação e motivo ou SEM RESTRIÇÕES ESPECÍFICAS apenas após análise. Se o equipamento ou padrão não tiver código fiel, manter pendente.'].filter(Boolean).join('\n')
let task=advice+' · '+count+' casos com requisito coincidente. Não é uma previsão de desbloqueio.'+(phase.includes('POWER')?' Observação de potência por praticante, ID e revisão sempre obrigatória.':'')+(x===200?' A matriz original não mede a redução de massa gorda.':'')
let reviewKey=c.extra?'NOV'+i:'T'+x
items.push({id:-10000-i,exerciseId:c.extra?null:x,reviewKey,sourceRevision:old?.revision??null,sourceItem:old?.item??null,devRevision:db?.revision??null,original:name,task,evidence,fields:Object.fromEntries(labels.map((k,i)=>[k,values[i]])),choices,priority:severity,batch:category,media:c.media||'Sem vídeo',prior:db?'DEV '+x+' · '+db.name:'Identidade DEV por confirmar',group:'Revisão técnica',ref:c.ref||'',sha:'',state:'Parecer técnico condicionado',refs:c.refs||{},score:count,slug:key,unresolved:!c.extra&&(!db||db.canonical!==x||(!old&&db.name!==c.original)),locked:m.restrictions?.length?restrictions:null})
}
cards.forEach(append)
for(let x of approved.filter(r=>r.item.startsWith('V'))){let f=x.document.fields;append({id:x.id,fields:{...f,'Nome inglês':x.document.original,'Dificuldade':f['Experiência'],'NASM OPT':f['Fases OPT'],Principais:f['Músculos principais'],'Secundários e estabilizadores':f['Secundários e estabilizadores'],Precauções:f['Restrições e precauções']},refs:x.document.refs},items.length+800)}
extra.forEach(([name,execution,kit,main,href,d],i)=>append({extra:d,id:-100-i,fields:{'Nome inglês':name,Equipamento:kit,Principais:main,Dificuldade:'Inicial','NASM OPT':'Proposta 1','Execução técnica':execution},refs:{'Referência do gesto':href}},900+i))
items.sort((a,b)=>a.priority.localeCompare(b.priority)||a.batch.localeCompare(b.batch)||b.score-a.score||a.id-b.id)
items.forEach((v,i)=>{v.position=100+i;let g=group.get(v.slug);if(g.length>1)v.task+=' Confirmar distinção entre as variantes DEV '+g.join(', ')+'.';delete v.slug})
if(new Set(items.map(x=>x.id)).size!==items.length||items.filter(x=>x.sourceItem).length!==18||items.some(x=>Object.values(x.fields).some(f=>typeof f!=='string'||f.length>1500)))throw Error('queue')
console.log(items.length,items.filter(x=>x.priority==='P1').length,items.filter(x=>x.unresolved).length)
write('review30/coverage.json',JSON.stringify(items))

let rows=JSON.parse(read("review30/coverage.json"))
const sql=["BEGIN;","SET LOCAL statement_timeout='15s';","DO $$ BEGIN IF current_database()<>'proact_lab' OR (SELECT count(*) FROM hybrid_review_dev.approved30)<>30 THEN RAISE EXCEPTION 'Source changed'; END IF; END $$;"]
for(let offset=0;offset<rows.length;offset+=12){
 const data=Buffer.from(JSON.stringify(rows.slice(offset,offset+12))).toString('base64')
 sql.push("INSERT INTO hybrid_review_dev.cards(batch,item,document) SELECT 'coverage-v2',d->>'reviewKey',d FROM jsonb_array_elements(convert_from(decode('"+data+"','base64'),'UTF8')::jsonb) d ON CONFLICT DO NOTHING;")
}
sql.push(`DO $$ BEGIN IF (SELECT count(*) FROM hybrid_review_dev.cards WHERE batch='coverage-v2')<>769 OR
(SELECT count(*) FROM hybrid_review_dev.cards c JOIN hybrid_review_dev.resolved30 a ON a.item=c.document->>'sourceItem' AND a.revision=(c.document->>'sourceRevision')::int AND a.exercise_id=(c.document->>'exerciseId')::bigint WHERE c.batch='coverage-v2')<>18 THEN RAISE EXCEPTION 'Source collision'; END IF; END $$;
CREATE OR REPLACE VIEW hybrid_review_dev.technical_approved AS
SELECT c.item,(c.document->>'exerciseId')::bigint exercise_id,d.fields,d.revision,d.recorded_at,d.reviewer,c.document->>'original' exercise_name
FROM hybrid_review_dev.cards c
JOIN LATERAL (SELECT e.* FROM hybrid_review_dev.events e WHERE e.batch=c.batch AND e.item=c.item ORDER BY revision DESC LIMIT 1) d ON true
LEFT JOIN hybrid_review_dev.resolved30 a ON a.item=c.document->>'sourceItem' AND a.revision=(c.document->>'sourceRevision')::int AND a.exercise_id=(c.document->>'exerciseId')::bigint
LEFT JOIN registos.exercise_catalog_metadata m ON m.exercise_id=(c.document->>'exerciseId')::bigint
WHERE c.batch='coverage-v2' AND d.status='Aprovada' AND NOT (c.document->>'unresolved')::boolean AND (c.document->>'sourceItem' IS NULL OR a.item IS NOT NULL)
AND (c.document->>'devRevision')::bigint IS NOT DISTINCT FROM m.revision;
COMMIT;
SELECT batch,count(*) FROM hybrid_review_dev.cards GROUP BY batch;
SELECT count(*) FROM hybrid_review_dev.technical_approved;`)
write('review30/coverage.sql',sql.join('\n'))
