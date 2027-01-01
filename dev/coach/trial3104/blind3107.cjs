// Offline-only. Keep the key outside the evaluator's directory.
const fs=require('node:fs'),crypto=require('node:crypto'),assert=require('node:assert/strict')
const path=require('node:path')
const corpus=fs.readFileSync(path.join(__dirname,'cases.json'),'utf8').trim().replaceAll('\r','')
assert.equal(crypto.createHash('sha256').update(corpus).digest('hex'),'44c9b53656efc2c254f85a7f8225dba7727ee500b26bb91d9809e255c05290f2')
const cases=JSON.parse(corpus).slice(8)
assert.deepEqual(cases.map(c=>c.id),[41,42,43,44,45,56,57,59,60])
const [localPath,approvedPath,keyPath,sheetPath]=process.argv.slice(2)
const local=JSON.parse(fs.readFileSync(localPath,'utf8'))
const dry=approvedPath==='--dry'
const reviewed=dry?cases.map(c=>({id:c.id,approved:true,text:'Teste offline'})):JSON.parse(fs.readFileSync(approvedPath,'utf8'))
assert.equal(reviewed.length,9)
const key={},sheet=cases.map(c=>{
 const [a]=local.filter(r=>r.id===c.id)
 const [b]=reviewed.filter(r=>r.id===c.id)
 assert.equal(local.filter(r=>r.id===c.id).length,1)
 assert.equal(b.approved,true)
 assert([a.local,b.text].every(s=>typeof s==='string'&&s.trim()))
 const flip=crypto.randomInt(2)
 key[c.id]=flip?'A':'B'
 return {...c,A:flip?b.text:a.local,B:flip?a.local:b.text,scoreA:null,scoreB:null,preference:null}
})
if(dry){
 assert(sheet.every(x=>x[key[x.id]]==='Teste offline'))
 console.log('9 pares simulados. Nenhuma avaliação ou chave guardada.')
}else{
 assert.notEqual(path.dirname(path.resolve(keyPath)),path.dirname(path.resolve(sheetPath)))
 fs.writeFileSync(keyPath,JSON.stringify(key),{flag:'wx',mode:0o600})
 fs.writeFileSync(sheetPath,JSON.stringify(sheet,null,2),{flag:'wx'})
}
