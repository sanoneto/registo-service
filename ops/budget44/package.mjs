import {readFileSync, mkdirSync, writeFileSync} from 'node:fs'
import {join,resolve} from 'node:path'
import {crc32} from 'node:zlib'
import {createHash} from 'node:crypto'

if (!process.argv[2]) throw Error('Indique um diretório novo para o pacote')
const dest=resolve(process.argv[2])
const scripts=[
  ['V40__expired_module_trials.sql',2096510569],
  ['V41__business_workspace.sql',1051322427],
  ['V42__personal_access.sql',754844896],
  ['V43__vault_and_hours_access.sql',-325439095],
  ['V44__orcamento_premium.sql',214628195]
]
const files=new Map()
for(const [name,expected] of scripts){
  const path=(name.startsWith('V44__')?'./sql/':'../hours40/sql/')+name
  const body=readFileSync(new URL(path,import.meta.url))
  const actual=crc32(body.toString('utf8').replace(/^\uFEFF/,'').replace(/[\r\n]/g,''))|0
  if(actual!==expected)throw Error('SQL divergente '+name)
  files.set('sql/'+name,body)
}
for(const name of ['flyway.conf','preflight.sql','check.sql']){
  files.set(name,readFileSync(new URL(name,import.meta.url)))
}
mkdirSync(dest)
mkdirSync(join(dest,'sql'))
const manifest=[]
for(const [name,body] of files){
  writeFileSync(join(dest,name),body,{flag:'wx'})
  manifest.push(createHash('sha256').update(body).digest('hex')+'  '+name)
}
writeFileSync(join(dest,'SHA256SUMS'),manifest.join('\n')+'\n',{flag:'wx'})
console.log('Pacote rc39 V40–V44 verificado')
