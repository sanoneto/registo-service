// Read-only inputs. No change of editorial state or injection of draft metadata into the planner.
import {readFileSync,writeFileSync} from 'node:fs';
import assert from 'node:assert/strict';
const [source,matrix,output,active]=process.argv.slice(2);
const cards=Object.values(JSON.parse(readFileSync(source,'utf8')));
assert.equal(cards.length,786);
const phases=['STABILIZATION_ENDURANCE','STRENGTH_ENDURANCE','MUSCULAR_DEVELOPMENT','MAXIMAL_STRENGTH','POWER'];
const levels=['LOW','MODERATE','HIGH'];
const kits=['Corpo','Tapete e banda','Halteres e banco','Ginásio'];
const cases=readFileSync(matrix,'utf8').trim().split(/\r?\n/).map(line=>{
 const [phase,goal,level,kit,status,reason,result]=line.split('|');
 const gaps=status==='VALIDATED_PREVIEW'?JSON.parse(result).gaps.map(g=>g.replace(/^MISSING_/,'')):null;
 return {phase:phases.indexOf(phase)+1,goal,level,kit:+kit,reason,gaps};
});
assert.equal(cases.length,120);
const release=JSON.parse(readFileSync(active,'utf8'));
const requirements=['SQUAT','HINGE','HORIZONTAL_PUSH','HORIZONTAL_PULL','VERTICAL_PUSH','VERTICAL_PULL'];
function inventory(r){
 const kit=[[],['MAT','RESISTANCE_BAND'],['DUMBBELL','BENCH']][r.kit];
 const rows=release.map(x=>x.metadata).filter(m=>levels.indexOf(m.difficulty)<=levels.indexOf(r.level)
  && ((m.experience.includes(r.level)&&m.optPhases.includes(phases[r.phase-1]))||
      m.eligibilityExtensions?.some(e=>e.phase===phases[r.phase-1]&&e.level===r.level))
  && (!kit||[m.equipment,...m.alternativeEquipment].some(list=>list.every(k=>kit.includes(k)))));
 const gaps=requirements.filter(g=>!rows.some(m=>m.patterns.includes(g)));
 if(!rows.some(m=>m.primaryMuscles.includes('HAMSTRINGS')))gaps.push('NO_DIRECT_HAMSTRINGS');
 if(!rows.some(m=>m.goals.includes(r.goal)))gaps.push('NO_GOAL_MATCH');
 return gaps.join(', ');
}
const verified=cases.filter(x=>x.gaps?.length);
const candidates=[];
const equipment=new Map([['Peso corporal',[0,1,2,3]],['Halteres',[2,3]],['Halteres, Banco',[2,3]],['Elástico',[1,3]],['Máquina de puxada vertical',[3]],['Máquina Smith',[3]],['Barra',[3]]]);
for(const c of cards){
 if(release.some(x=>x.id===c.id)||c.prod===520)continue;
 const f=c.fields,name=f['Nome inglês'],kit=equipment.get(f.Equipamento);
 const phase=f['NASM OPT'].match(/^Fase\(s\) ([1-5](?:, [1-5])*)/);
 const level=['Inicial','Intermédia','Avançada'].indexOf(f.Dificuldade);
 if(!phase||!kit||level<0||c.status!=='Pendente'||c.prod==null||/divergente|incompatível|Bloqueado/i.test(c.media))continue;
 const rules=[
 [/^(?:Bodyweight|Sumo|Dumbbell Front|Front) Squat$/,'SQUAT'],
 [/^(?:Single-Leg Stiff-Leg Deadlift|(?:Single-Leg |Dumbbell |Barbell )?Romanian Deadlift|(?:Smith Machine |Barbell )?Good Morning)$/,'HINGE'],
 [/^(?:Knee |Hand-Release |Wide |Diamond )?Push-Up$/,'HORIZONTAL_PUSH'],
 [/^(?:Pike Push-Up|Dumbbell Shoulder Press|Barbell Military Press)$/,'VERTICAL_PUSH'],
 [/^(?:Front |Wide-Grip |Single-Arm )?Lat Pulldown$/,'VERTICAL_PULL'],
 [/^(?:Chest-Supported (?:Incline )?Dumbbell|Dumbbell Bent-Over|Seated Resistance Band|Single-Arm Dumbbell) Row$/,'HORIZONTAL_PULL']
 ];
 const match=rules.find(([re])=>re.test(name)); if(!match)continue;
 const slots=[match[1]];
 if(/isquiotibiais/i.test(f.Principais))slots.push('NO_DIRECT_HAMSTRINGS');
 const impact=new Set();
 for(const x of verified)if(kit.includes(x.kit)&&phase[1].split(', ').includes(String(x.phase))&&levels.indexOf(x.level)>=level)
   for(const g of x.gaps)if(slots.includes(g))impact.add(cases.indexOf(x)+'/'+g);
 if(impact.size)candidates.push({c,impact});
}
const rank=x=>(x.c.media==='Sem referência'?50:0)+Number(x.c.priority[1])*10+(/Imagem compatível/.test(x.c.media)?0:/Título compatível/.test(x.c.media)?1:5);
candidates.sort((a,b)=>rank(a)-rank(b)||a.c.id-b.c.id);
const possible=new Set(candidates.flatMap(x=>[...x.impact]));
const all=new Set([...possible].filter(slot=>{
 const i=slot.split('/')[0];
 return cases[i].gaps.every(g=>possible.has(i+'/'+g));
}));
let best=candidates;
function search(left,picked){
 if(!left.size){if(picked.length<best.length)best=picked;return}
 if(picked.length>=best.length)return;
 const groups=[...left].map(g=>candidates.filter(x=>x.impact.has(g))).sort((a,b)=>a.length-b.length);
 for(const x of groups[0])search(new Set([...left].filter(g=>!x.impact.has(g))),[...picked,x]);
}
search(all,[]);
const linked=(x,i)=>[...x.impact].some(k=>k.startsWith(i+'/'));
const closes=(x,i)=>cases[i].gaps.every(g=>x.impact.has(i+'/'+g));
const stats=best.map(x=>({id:x.c.id,prod:x.c.prod,batch:x.c.batch,name:x.c.fields['Nome inglês'],media:x.c.media,
 partial:cases.filter((r,i)=>linked(x,i)).length,alone:cases.filter((r,i)=>linked(x,i)&&closes(x,i)).length})).sort((a,b)=>b.alone-a.alone||b.partial-a.partial);
const quote=s=>'"'+String(s).replaceAll('"','""')+'"';
const csv=(file,rows)=>writeFileSync(output+'/'+file,'\uFEFF'+rows.map(row=>row.map(quote).join(';')).join('\n')+'\n');
csv('fila.csv',[['DEV','PROD','Lote','Nome','Vídeo','Combinações com lacuna relevante','Potencial isolado','Estado'],...stats.map(s=>[...Object.values(s),'Pendente'])]);
csv('lacunas.csv',[['OPT','Objetivo','Experiência','Equipamento','Lacunas ou bloqueio','IDs DEV propostos','Lacunas sem correspondência','Padrões ausentes nos metadados para fase, nível e equipamento'],...cases.map((r,i)=>[r.phase,r.goal,r.level,kits[r.kit],r.gaps?r.gaps.join(', ')||'Completo':r.reason,best.filter(x=>linked(x,i)).map(x=>x.c.id).join(', '),r.gaps?r.gaps.filter(g=>!best.some(x=>x.impact.has(i+'/'+g))).join(', '):'Sem rascunho para medir padrões',inventory(r)])]);
console.log(candidates.length,all.size,stats.map(x=>[x.id,x.name,x.partial,x.alone]),'potencial conjunto',verified.filter(x=>x.gaps.every(g=>all.has(cases.indexOf(x)+'/'+g))).length);
