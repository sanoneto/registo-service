import {readFileSync as read, writeFileSync as write, copyFileSync, readdirSync} from 'node:fs'
import {resolve, join} from 'node:path'
import {execFileSync} from 'node:child_process'
import {fileURLToPath} from 'node:url'
import {crc32} from 'node:zlib'
import {createHash} from 'node:crypto'

if (!process.argv[2]) throw Error('Indique uma pasta nova.')
const dest=resolve(process.argv[2])
const migration='V45__aprovacao_plano.sql'
const src=new URL('../../src/main/resources/db/migration/'+migration,import.meta.url)
if ((crc32(read(src,'utf8').replace(/[\r\n]/g,''))|0)!==711037811)
    throw Error('V45 diferente da versão ensaiada.')
execFileSync(process.execPath,[fileURLToPath(new URL('../budget44/package.mjs',import.meta.url)),dest])
copyFileSync(src,join(dest,'sql',migration))
const conf=join(dest,'flyway.conf')
write(conf,read(conf,'utf8').replace('flyway.target=44','flyway.target=45'))
// O controlo final V44 é a condição de entrada desta etapa.
write(join(dest,'preflight.sql'),read(join(dest,'check.sql'),'utf8')+
    "\nBEGIN READ ONLY;\nSELECT weight FROM registos.exercise_history LIMIT 0;\nROLLBACK;\n")
write(join(dest,'check.sql'),read(new URL('check.sql',import.meta.url)))
const files=['flyway.conf','preflight.sql','check.sql',...readdirSync(join(dest,'sql')).sort().map(f=>'sql/'+f)]
write(join(dest,'SHA256SUMS'),files.map(f=>createHash('sha256').update(read(join(dest,f))).digest('hex')+'  '+f+'\n').join(''))
