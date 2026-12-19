import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { copyFileSync, mkdirSync, readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { resolve } from 'node:path';

const [origemTreino, origemFiscal, destino] = process.argv.slice(2);
assert.ok(origemTreino && origemFiscal && destino, 'Indicar os diretórios do treino, fiscal e destino.');
const indexar = origem => {
    const resultado = new Map();
    for (const nome of readdirSync(origem)) {
        const match = /^V(\d+)__.+\.sql$/.exec(nome);
        if (!match) continue;
        const versao = Number(match[1]);
        assert.ok(!resultado.has(versao), 'Versão duplicada no diretório de origem: ' + versao);
        resultado.set(versao, nome);
    }
    return resultado;
};
const treino = indexar(origemTreino);
const fiscal = indexar(origemFiscal);
const sha = path => createHash('sha256').update(readFileSync(path)).digest('hex');
assert.deepEqual([...treino.keys()].sort((a,b) => a-b), Array.from({length:18}, (_,i) => i+1));
assert.deepEqual([...fiscal.keys()].sort((a,b) => a-b), [...Array.from({length:12}, (_,i) => i+1),22]);
for (let versao=1; versao<=8; versao++) {
    assert.equal(treino.get(versao), fiscal.get(versao));
    assert.equal(sha(resolve(origemTreino, treino.get(versao))), sha(resolve(origemFiscal, fiscal.get(versao))));
}

mkdirSync(destino, {recursive:true});
assert.equal(readdirSync(destino).length, 0, 'O destino deve ser uma pasta vazia de preparação.');
const manifesto=[];
function copiar(versao, nome, origem, nomeNovo) {
    const entrada=resolve(origem,nome);
    const saida=resolve(destino,nomeNovo);
    copyFileSync(entrada,saida);
    assert.equal(sha(entrada),sha(saida));
    manifesto.push({versao, origem:nome, ficheiro:nomeNovo, sha256:sha(saida)});
}
for (let versao=1; versao<=18; versao++) copiar(versao,treino.get(versao),origemTreino,treino.get(versao));
for (let versao=9; versao<=12; versao++) {
    const nome=fiscal.get(versao);
    assert.match(nome,/^V\d+__create_faturas_/);
    copiar(versao+14,nome,origemFiscal,nome.replace(/^V\d+__/, 'V'+(versao+14)+'__'));
}
copiar(27,fiscal.get(22),origemFiscal,fiscal.get(22).replace(/^V22__/, 'V27__'));
assert.equal(new Set(manifesto.map(m => m.versao)).size,23);
writeFileSync(resolve(destino,'manifesto.json'), JSON.stringify(manifesto,null,2)+'\n');
console.log('Sequências integradas V1–V18 e V23–V27 preparadas. O histórico fiscal independente mantém nomes e checksums.');
