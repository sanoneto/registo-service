const fs=require('node:fs'),assert=require('node:assert/strict')
const get=x=>JSON.parse(fs.readFileSync(x+'.json','utf8'))
const studio=get('studio'),db=get('hybrid_v2_dev'),refs=db.map(x=>x.id)
const cases=fs.readFileSync('resultado.csv','utf8').trim().split(/\r?\n/).map(x=>x.split(';')).filter(x=>x[4]==='FULL')
const esc=x=>String(x).replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;')
const queue=[...refs].map(id=>{
 const v=db.find(x=>x.id===id)
 const match=studio.some(x=>x.id===id&&x.name===v.name)
 return {id,name:v.name,match,verified:get('verified').includes(id),source:v.video,plans:cases.flatMap((x,n)=>x[7].split(/[+,]/).includes(String(id))?[n+1]:[])}
}).sort((a,b)=>Number(a.verified)-Number(b.verified)||b.plans.length-a.plans.length||a.id-b.id)
console.log('Vídeos',queue.length,'ID e nome',queue.filter(x=>x.match).length,'Pendentes',queue.filter(x=>!x.verified).map(x=>x.id))
const panel='<section id="videos"><a href="#top">↑ Índice</a><h2>Preparação para o Video Studio</h2><p>Confirmar a variante e os direitos de utilização comercial antes da importação. A coincidência do ID e do nome não comprova a execução. Nenhum ficheiro foi importado.</p>'+queue.map(x=>'<div><b>#'+x.id+' · '+esc(x.name)+'</b><br>Planos '+x.plans.join(', ')+' · '+esc(x.source)+'<br>'+(x.match?'ID e nome coincidem':'Reconciliar identidade no Studio')+' · '+(x.verified?'Conteúdo verificado':'Rever conteúdo')+' · Direitos por comprovar</div>').join('')+'</section>'
const csv=v=>'"'+String(v).replaceAll('"','""')+'"'
fs.writeFileSync('fila-studio.csv','exercise_id,exercise_name,planos,identidade,conteudo,licenca\n'+queue.map(x=>[x.id,x.name,x.plans.join(' '),x.match?'ID_NOME':'RECONCILIAR',x.verified?'VERIFICADO':'PENDENTE','POR_COMPROVAR'].map(csv).join(',')).join('\n'))
const html=fs.readFileSync('percursos.html','utf8').replace('<h1>','<a href="#videos">Fila audiovisual · 25 exercícios</a><h1>').replace('</main>',panel+'</main>')
const src=fs.readFileSync('../../review30/local-pre8.mjs','utf8')
const mark="if(req.method==='GET'&&p===api)return send(200,await list())"
assert.ok(src.includes(mark))
const entry="if(req.method==='GET'&&p===api+'/percursos'){res.setHeader('Cache-Control','private, no-store');return send(200,{html:"+JSON.stringify(html)+"})}"
fs.writeFileSync('../../review30/with-plans.mjs',src.replace(mark,()=>entry+'\n  '+mark))
