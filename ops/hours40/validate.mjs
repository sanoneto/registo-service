import {readFileSync as read, readdirSync} from 'node:fs';
import {join} from 'node:path';
import {crc32} from 'node:zlib';
const root = process.argv[2];
const rows = read(new URL('./expected-v39.tsv', import.meta.url),'utf8').trim().split(/\r?\n/).map(s=>s.split('\t'));
if (rows.length !== 34) throw Error('Referência incompleta');
const scripts = rows.filter(row=>row[2].endsWith('.sql'));
scripts.push(['proact_release','40','V40__expired_module_trials.sql','2096510569','t']);
scripts.push(['proact_release','41','V41__business_workspace.sql','1051322427','t']);
scripts.push(['proact_release','42','V42__personal_access.sql','754844896','t']);
scripts.push(['proact_release','43','V43__vault_and_hours_access.sql','-325439095','t']);
let ok = 0;
for (const [schema,,name,expected,status] of scripts) {
  try {
    const sql = read(join(root,schema==='public'?'public':'sql',name),'utf8');
    const actual = crc32(sql.replace(/^\uFEFF/,'').replace(/[\r\n]/g,'')) | 0;
    if (actual !== Number(expected) || status !== 't') throw Error('checksum ou estado divergente');
    ok++;
  } catch (e) { console.error(name,e.code || e.message); process.exitCode = 1; }
}
for (const file of readdirSync(join(root,'sql'))) {
  if (!scripts.some(row=>row[0]==='proact_release' && row[2]===file)) throw Error('Ficheiro inesperado '+file);
}
console.log(ok+'/'+scripts.length+' SQL incluindo V43');
