const allowed={"Padrões":["SQUAT","HINGE","LUNGE","HORIZONTAL_PUSH","HORIZONTAL_PULL","VERTICAL_PUSH","VERTICAL_PULL","ROTATION","ANTI_ROTATION","TRUNK_FLEXION","ANTI_EXTENSION","LATERAL_FLEXION","ANTI_LATERAL_FLEXION","CARRY","LOCOMOTION","BALANCE","MOBILITY","ISOLATION"],"Músculos principais":["PECTORALS","LATISSIMUS_DORSI","TRAPEZIUS","RHOMBOIDS","DELTOIDS","ROTATOR_CUFF","BICEPS","TRICEPS","FOREARMS","ABDOMINALS","OBLIQUES","ERECTOR_SPINAE","GLUTEALS","QUADRICEPS","HAMSTRINGS","ADDUCTORS","HIP_FLEXORS","CALVES","TIBIALIS_ANTERIOR"],"Músculos secundários":["PECTORALS","LATISSIMUS_DORSI","TRAPEZIUS","RHOMBOIDS","DELTOIDS","ROTATOR_CUFF","BICEPS","TRICEPS","FOREARMS","ABDOMINALS","OBLIQUES","ERECTOR_SPINAE","GLUTEALS","QUADRICEPS","HAMSTRINGS","ADDUCTORS","HIP_FLEXORS","CALVES","TIBIALIS_ANTERIOR","SEM SECUNDÁRIOS"],"Equipamento":["BARBELL","DUMBBELL","KETTLEBELL","CABLE","MACHINE","BENCH","RACK","PULL_UP_BAR","RESISTANCE_BAND","MAT","STEP","STABILITY_BALL","MEDICINE_BALL","SUSPENSION_TRAINER","BIKE","TREADMILL","ROWER","SEM MATERIAL"],"Contrações":["CONCENTRIC","ECCENTRIC","ISOMETRIC"],"Objetivos":["MOBILITY","BALANCE","ENDURANCE","STRENGTH","HYPERTROPHY","POWER","GENERAL_FITNESS","FAT_LOSS"],"Planos anatómicos":["SAGITTAL","FRONTAL","TRANSVERSE"],"Fases OPT":["1","2","3","4","5"],"Experiência":["LOW","MODERATE","HIGH"],"Capacidade funcional":["INDEPENDENT","NEEDS_ADAPTATION","NEEDS_SUPERVISION"]}
const guide=Object.fromEntries(Object.entries(allowed).map(([field,options])=>['ajuda:'+field,options]))
function invalid(card,fields){
 if(card.unresolved)return 'Identidade DEV'
 for(const [key,value] of Object.entries(fields)){
  if(value.includes('POR DEFINIR'))return key
  if(card.choices[key]&&!card.choices[key].includes(value))return key
  if(allowed[key]){
   const codes=value.split(',').map(t=>t.trim())
   if(codes.some(v=>!allowed[key].includes(v))||new Set(codes).size!==codes.length||codes.length>1&&codes.some(v=>v.startsWith('SEM ')))return key
  }
 }
 if(fields['Músculos principais'].split(',').some(k=>fields['Músculos secundários'].split(',').map(x=>x.trim()).includes(k.trim())))return 'Músculos secundários'
 const r=fields['Restrições clínicas'].trim()
 if(card.locked&&!r.includes(card.locked))return 'Restrições clínicas (preservar a regra existente)'
 if(r!=='SEM RESTRIÇÕES ESPECÍFICAS'&&r.split('\n').some(line=>!(/^[A-Z][A-Z0-9_]{1,39} (EXCLUDE|REQUIRE_PROFESSIONAL_REVIEW) .{3,}/.test(line))))return 'Restrições clínicas (CÓDIGO REQUIRE_PROFESSIONAL_REVIEW motivo ou CÓDIGO EXCLUDE motivo)'
 return null
}

export {invalid,guide}
