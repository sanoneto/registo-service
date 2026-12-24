const fs=require('node:fs'),assert=require('node:assert/strict')
const get=x=>JSON.parse(fs.readFileSync(x+'.json','utf8'))
const pool=get('review30-input'),db=get('hybrid_v2_dev')
const cards=[...get('../../review30/resolved').map(x=>x.document),...get('../../pilot-approved'),...get('../../../editor-live/catalog786/cards')]
const esc=x=>String(x).replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;')
const time=x=>Math.floor(x/60)+' min '+x%60+' s'
const cases=fs.readFileSync('resultado.csv','utf8').trim().split(/\r?\n/).map(x=>x.split(';')).filter(x=>x[4]==='FULL')
assert.equal(cases.length,8)
const refs=new Set(),titles=[]
const pages=cases.map(([phase,goal,level,kit,,,,expected],i)=>{
 const p=get('plan-'+(i+1)),w=p.weeks
 assert.equal(kit,'3')
 assert.deepEqual(p.gaps,[]);assert.deepEqual(p.issues,[])
 assert.equal(w.READY.length,4);assert.equal(w.SUSPEND[0].workSets,0)
 assert.ok(w.REDUCED.every(x=>x.workSets<=w.READY[0].workSets))
 assert.ok(w.DELOAD.every(x=>x.workSets<=w.READY[0].workSets))
 assert.equal(p.plan.sessions.length,3)
 const title='OPT '+(phase==='STRENGTH_ENDURANCE'?2:3)+' · '+({GENERAL_FITNESS:'Condição geral',ENDURANCE:'Resistência muscular',STRENGTH:'Força',HYPERTROPHY:'Hipertrofia'})[goal]+' · '+(level==='HIGH'?'Avançado':'Intermédio')
 titles.push(title)
 const ids=[]
 const sessions=p.plan.sessions.map(s=>{
 assert.ok(p.seconds[s.day]>0&&p.seconds[s.day]<=4500)
 return '<h3>'+({MONDAY:'Segunda-feira',WEDNESDAY:'Quarta-feira',FRIDAY:'Sexta-feira'})[s.day]+' · '+time(p.seconds[s.day])+'</h3>'+s.blocks.map(b=>'<div>'+b.items.map(({dose:d,holdSeconds:h})=>{
 const id=d.exerciseId,c=cards.find(x=>(x.exerciseId??x.id)===id),v=db.find(x=>x.id===id)
 assert.ok(c&&v&&pool.find(x=>x.id===id).revision===d.catalogRevision)
 const f=c.fields
 assert.ok(f.Equipamento&&f['Execução técnica'])
 refs.add(id);ids.push(id)
 return '<details><summary><b>'+esc(v.name)+'</b> · '+d.sets+' × '+(h?h+' s':d.reps)+(d.percent1rm?' · '+d.percent1rm+'% de 1RM':'')+' · '+d.tempo.slice(-3).split('').join('–')+'</summary><p>#'+id+' · '+esc(f.Equipamento)+'</p><p>'+esc(f['Execução técnica'])+'</p><p>Vídeo · '+esc(v.video)+' · '+(c.state==='CONTENT_VERIFIED'?'conteúdo verificado':'revisão pendente')+' · licença por confirmar</p></details>'
 }).join('')+'<small>Descanso entre exercícios '+b.restBetweenExercisesSeconds+' s · após a ronda '+b.restAfterRoundSeconds+' s</small></div>').join('')
 }).join('')
 assert.deepEqual(ids,expected.split(/[+,]/).map(Number))
 return '<section id="p'+(i+1)+'"><a href="#top">↑ Índice</a><h2>'+title+'</h2><p>Periodização '+(p.mode==='LINEAR'?'linear':'ondulatória')+' · referência para revisão</p>'+w.READY.map(x=>'<p><b>Semana '+x.week+'</b> · '+x.workSets+' séries de trabalho · '+x.dynamicReps+' repetições dinâmicas · '+time(x.seconds)+'<br>'+esc(x.instruction)+'</p>').join('')+sessions+'</section>'
})
assert.equal(refs.size,25)
fs.writeFileSync('percursos.html','<!doctype html><html lang="pt-PT"><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>ProAct · Revisão V2</title><style>body{background:#091527;color:#eff8ff;font:16px/1.5 system-ui;max-width:860px;margin:auto;padding:20px}a,h3{color:#65dfce}a{display:block;padding:6px}section{margin:40px 0;border-top:1px solid #65dfce;padding-top:20px}div{background:#152a42;padding:14px;border-radius:12px;margin:9px 0}summary{cursor:pointer;padding:7px}small{color:#b6cadd}@media print{section{break-before:page}body,div,a,h3,small{background:white;color:black}}</style><main id="top"><h1>ProAct · Oito percursos DEV</h1><p>Perfis sintéticos · Ginásio · 3 sessões semanais · limite de 75 minutos por sessão. Apenas para revisão profissional. Abra cada exercício para consultar a técnica e o material.</p><p>As sessões mostram a dose de referência. As semanas seguintes exigem revisão. Confirmar preparação, retorno à calma, tolerância, RPE e RIR antes de progredir. Com recuperação reduzida, reavaliar antes de repetir. Em suspensão, interromper a execução. Nenhuma licença audiovisual foi comprovada.</p>'+titles.map((t,i)=>'<a href="#p'+(i+1)+'">'+(i+1)+' · '+t+'</a>').join('')+pages.join('')+'</main></html>')
