import test from 'node:test'
import assert from 'node:assert/strict'
import {invalid} from './rules.mjs'
const card={choices:{Estabilidade:['LOW','HIGH']}}
const fields={'Padrões':'HINGE','Músculos principais':'GLUTEALS','Músculos secundários':'HAMSTRINGS','Estabilidade':'LOW','Restrições clínicas':'TEST_RESTRICTION REQUIRE_PROFESSIONAL_REVIEW Rever'}
test('proposta com campos completos',()=>assert.equal(invalid(card,fields),null))
test('bloqueio sem identidade',()=>assert.ok(invalid({...card,unresolved:true},fields)))
test('bloqueio por campos desconhecidos ou incompatíveis',()=>{
for (const edit of [{'Estabilidade':'POR DEFINIR'},{'Estabilidade':'falso'},{'Músculos secundários':'GLUTEALS'},{'Padrões':'INVALID'},{'Restrições clínicas':'n/a'},{Equipamento:'SEM MATERIAL,BENCH'}])assert.ok(invalid(card,{...fields,...edit}))
})
test('não permite retirar restrição',()=>assert.ok(invalid({...card,locked:fields['Restrições clínicas']},{...fields,'Restrições clínicas':'SEM RESTRIÇÕES ESPECÍFICAS'})))
