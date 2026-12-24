import http from 'node:http'
import fs from 'node:fs'
import path from 'node:path'
import {createHash} from 'node:crypto'
import pg from 'pg'
const qa=process.env.QA==='yes', batch=qa?'qa-v1':'review30-v1'
const authority='127.0.0.1:41990', origin='http://'+authority
const pool=new pg.Pool({host:'proact-dev-integracao-db-1',database:'proact_lab',user:'hybrid_review30_dev',max:4,connectionTimeoutMillis:4000,statement_timeout:5000})
pool.on('error',()=>console.error('DEV database disconnected'))
const api='/api/review30'
import {invalid,guide} from './rules.mjs'
async function list(){
 const {rows}=await pool.query(`select c.batch as source,c.document,coalesce(jsonb_agg(jsonb_build_object('revision',e.revision,'status',e.status,'note',e.note,'reviewer',e.reviewer,'time',e.recorded_at,'changed',e.changed) order by e.revision) filter(where e.revision is not null),'[]') as history,
 (select fields from hybrid_review_dev.events where batch=c.batch and item=c.item order by revision desc limit 1) as edits
 from hybrid_review_dev.cards c left join hybrid_review_dev.events e using(batch,item)
 where c.batch=ANY($1::text[]) group by c.batch,c.item order by c.batch,(c.document->>'position')::int`,[qa?[batch]:['coverage-v2',batch]])
 return rows.map(({document:d,history,edits,source})=>({...d,source,...(d.choices?{choices:{...guide,...d.choices}}:qa?{}:{batch:'Pareceres originais',priority:'Arquivo'}),fields:edits??d.fields,history,status:history.at(-1)?.status??'Pendente',revision:history.at(-1)?.revision??0}))
}
if((await list()).length!==(qa?2:799))throw Error('Missing DEV batch')
const types={'.html':'text/html;charset=utf-8','.css':'text/css','.js':'application/javascript','.svg':'image/svg+xml','.json':'application/json','.png':'image/png','.webp':'image/webp','.woff2':'font/woff2','.webmanifest':'application/manifest+json'}
const gateway='hv2-ui'
http.createServer(async(req,res)=>{
 const send=(status,value={})=>{res.writeHead(status,{'content-type':'application/json;charset=utf-8'});res.end(JSON.stringify(value))}
 res.setHeader('Cache-Control','no-store');res.setHeader('X-Content-Type-Options','nosniff');res.setHeader('X-Frame-Options','DENY')
 try{
 if(req.headers.host!==authority||req.headers.origin&&req.headers.origin!==origin||!req.url.startsWith('/')||req.url.startsWith('//'))return send(403)
 const u=new URL(req.url,origin),p=u.pathname
 const headers={host:authority,'x-forwarded-proto':'http'}
 for(const k of ['authorization','cookie','x-proact-web','accept','user-agent'])if(req.headers[k])headers[k]=req.headers[k]
 if(p===api||p.startsWith(api+'/')){
  const token=headers.authorization
  if(!token?.startsWith('Bearer '))return send(401)
  const check=await fetch('http://'+gateway+':8080/api/v1/planos/exercicios/admin/schema',{headers,redirect:'error',signal:AbortSignal.timeout(6000)})
  if(!check.ok||!Array.isArray((await check.json()).muscles))return send(403)
  const jwt=token.startsWith('Bearer web.')?headers.cookie?.split(';').map(x=>x.trim()).find(x=>x.startsWith('__Host-proact='))?.slice("__Host-proact=".length):token.slice(7)
  const claims=JSON.parse(Buffer.from(jwt.split('.')[1],'base64url'))
  if(!claims.roles?.includes('ESPECIALISTA')||!claims.userPublicId)return send(403)
  if(req.method==='GET'&&p===api)return send(200,await list())
  if(req.method!=='POST'||req.headers.origin!==origin||!req.headers['content-type']?.startsWith('application/json'))return send(403)
  let raw='';req.setEncoding('utf8');for await(const chunk of req){raw+=chunk;if(raw.length>32000)return send(413)}
  let data;try{data=JSON.parse(raw)}catch{return send(400)}
  const card=(await list()).find(c=>p===api+'/'+c.id)
  if(!card)return send(404)
  const {revision,status,note,fields,confirmed}=data
  if(revision!==card.revision)return send(409)
  const keys=Object.keys(card.fields),valid=(s,n)=>typeof s==='string'&&s.trim()&&s.length<=n
  if(confirmed!==true||!valid(note,600)||!['Aprovada','Corrigida','Rejeitada'].includes(status)||!fields||Object.keys(fields).length!==keys.length||keys.some(k=>!valid(fields[k],1500)))return send(422)
  const changed=keys.filter(k=>fields[k]!==card.fields[k])
  if((changed.length>0)!==(status==='Corrigida')||(card.status===status&&!changed.length))return send(422)
  if(card.choices&&status==='Aprovada'){
    const field=invalid(card,fields)
    if(field)return send(422,{field})
    if(card.sourceItem){
      const linked=await pool.query("select revision,status from hybrid_review_dev.events where batch='review30-v1' and item=$1 order by revision desc limit 1",[card.sourceItem])
      if(linked.rows[0]?.status!=='Aprovada'||linked.rows[0].revision!==card.sourceRevision)return send(409)
    }
  }
  const reviewer=createHash('sha256').update(claims.userPublicId).digest('hex')
  const result=await pool.query(`insert into hybrid_review_dev.events(batch,item,revision,status,fields,note,reviewer,changed)
   values ($1,$2,$3,$4,$5,$6,$7,$8) on conflict do nothing returning recorded_at`,[card.source,card.reviewKey,revision+1,status,fields,note.trim(),reviewer,changed])
  if(!result.rowCount)return send(409)
  const event={revision:revision+1,status,note:note.trim(),reviewer,changed,time:result.rows[0].recorded_at}
  return send(200,{...card,revision:event.revision,status,fields,history:[...card.history,event]})
 }
 if(p.startsWith('/api/')){
  if(req.method!=='GET'&&!(req.method==='POST'&&/^\/api\/auth\/(login|refresh|logout)$/.test(p)&&req.headers.origin===origin))return send(403)
  if(req.headers.origin)headers.origin=origin
  for(const k of ['content-length','content-type'])if(req.headers[k])headers[k]=req.headers[k]
  const proxy=http.request({hostname:gateway,port:8080,method:req.method,path:u.pathname+u.search,headers},up=>{res.writeHead(up.statusCode,up.headers);up.pipe(res)})
  proxy.on('error',()=>send(502));req.pipe(proxy);return
 }
 if(req.method!=='GET')return send(403)
 let f=path.resolve('/dist','.'+decodeURIComponent(p))
 if(f!=='/dist'&&!f.startsWith('/dist/'))return send(403)
 if(!fs.existsSync(f)||fs.statSync(f).isDirectory())f='/dist/index.html'
 res.writeHead(200,{'content-type':types[path.extname(f)]||'application/octet-stream'});fs.createReadStream(f).pipe(res)
 }catch(e){console.error('DEV',e.code||e.name);if(!res.headersSent)send(503);else res.end()}
}).listen(8080,'0.0.0.0',()=>console.log(batch+' ready'))
