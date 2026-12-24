type Fields=Record<string,string>
type Choices=Record<string,string[]>
const missing='POR DEFINIR', clinical='Restrições clínicas', none='SEM RESTRIÇÕES ESPECÍFICAS'
const terms:Fields={
  "POR DEFINIR": "Por definir",
  "BILATERAL": "Bilateral",
  "ALTERNATING": "Alternada",
  "ASYMMETRIC": "Assimétrica",
  "UNILATERAL": "Unilateral",
  "SINGLE_JOINT": "Monoarticular",
  "MULTI_JOINT": "Multiarticular",
  "SEM SECUNDÁRIOS": "Sem secundários",
  "SQUAT": "Agachamento",
  "HINGE": "Flexão da anca",
  "LUNGE": "Afundo",
  "HORIZONTAL_PUSH": "Empurrar horizontal",
  "HORIZONTAL_PULL": "Puxar horizontal",
  "VERTICAL_PUSH": "Empurrar vertical",
  "VERTICAL_PULL": "Puxar vertical",
  "ROTATION": "Rotação",
  "ANTI_ROTATION": "Antirrotação",
  "TRUNK_FLEXION": "Flexão do tronco",
  "ANTI_EXTENSION": "Antiextensão",
  "LATERAL_FLEXION": "Flexão lateral",
  "ANTI_LATERAL_FLEXION": "Resistência à flexão lateral",
  "CARRY": "Transporte",
  "LOCOMOTION": "Locomoção",
  "BALANCE": "Equilíbrio",
  "MOBILITY": "Mobilidade",
  "ISOLATION": "Isolamento",
  "PECTORALS": "Peitorais",
  "LATISSIMUS_DORSI": "Grande dorsal",
  "TRAPEZIUS": "Trapézio",
  "RHOMBOIDS": "Romboides",
  "DELTOIDS": "Deltoides",
  "ROTATOR_CUFF": "Coifa dos rotadores",
  "BICEPS": "Bicípite",
  "TRICEPS": "Tricípite",
  "FOREARMS": "Antebraços",
  "ABDOMINALS": "Abdominais",
  "OBLIQUES": "Oblíquos",
  "ERECTOR_SPINAE": "Eretores da coluna",
  "GLUTEALS": "Glúteos",
  "QUADRICEPS": "Quadricípite",
  "HAMSTRINGS": "Isquiotibiais",
  "ADDUCTORS": "Adutores",
  "HIP_FLEXORS": "Flexores da anca",
  "CALVES": "Gémeos e sóleo",
  "TIBIALIS_ANTERIOR": "Tibial anterior",
  "BARBELL": "Barra",
  "DUMBBELL": "Halteres",
  "KETTLEBELL": "Kettlebell",
  "CABLE": "Cabo",
  "MACHINE": "Máquina",
  "BENCH": "Banco",
  "RACK": "Suporte de barras",
  "PULL_UP_BAR": "Barra de elevações",
  "RESISTANCE_BAND": "Banda elástica",
  "MAT": "Tapete",
  "STEP": "Plataforma de step",
  "STABILITY_BALL": "Bola de estabilidade",
  "MEDICINE_BALL": "Bola medicinal",
  "SUSPENSION_TRAINER": "Fitas de suspensão",
  "BIKE": "Bicicleta",
  "TREADMILL": "Passadeira",
  "ROWER": "Remo",
  "SEM MATERIAL": "Sem material",
  "CONCENTRIC": "Concêntrica",
  "ECCENTRIC": "Excêntrica",
  "ISOMETRIC": "Isométrica",
  "ENDURANCE": "Resistência",
  "STRENGTH": "Força",
  "HYPERTROPHY": "Hipertrofia",
  "POWER": "Potência",
  "GENERAL_FITNESS": "Condição geral",
  "FAT_LOSS": "Perda de gordura",
  "SAGITTAL": "Sagital",
  "FRONTAL": "Frontal",
  "TRANSVERSE": "Transversal",
  "LOW": "Baixa",
  "MODERATE": "Moderada",
  "HIGH": "Elevada",
  "INDEPENDENT": "Autónomo",
  "NEEDS_ADAPTATION": "Necessita de adaptação",
  "NEEDS_SUPERVISION": "Necessita de supervisão"
}
const conditions:Fields={
 LOSS_OF_BALANCE_WITH_SINGLE_LEG_SUPPORT:'Perda de equilíbrio no apoio unipodal',
 PAIN_ON_LANDING:'Dor na receção ao solo',
 PAIN_WITH_OVERHEAD_LOAD:'Dor com carga acima da cabeça'
}
const actions:Fields={EXCLUDE:'Excluir',REQUIRE_PROFESSIONAL_REVIEW:'Exigir revisão profissional'}
const title=(k:string,v:string)=>k==='Fases OPT'?'Fase '+v:
 ['Controlo motor','Impacto'].includes(k)?({LOW:'Baixo',MODERATE:'Moderado',HIGH:'Elevado'} as Fields)[v]||terms[v]||v:terms[v]||v
const split=(v:string)=>v.split(',').map(x=>x.trim())
const parse=(line:string)=>line.match(/^([A-Z][A-Z0-9_]{1,39}) (EXCLUDE|REQUIRE_PROFESSIONAL_REVIEW) (.{3,})$/)
export function issue(k:string,d:Fields,c:Choices,locked?:string){
 const v=d[k].trim()
 if(!v||v.includes(missing))return k==='Condições técnicas'?'Descreva as condições técnicas.':'Por definir. Selecione uma opção.'
 if(k===clinical){
   const lines=v.split('\n')
   if(locked&&!lines.includes(locked))return 'É obrigatório preservar a restrição de origem.'
   if(v!==none&&lines.some(x=>!parse(x)||!parse(x)?.[3].trim()||parse(x)![3].trim().length<3))
     return 'Selecione a restrição e a ação e justifique com pelo menos três caracteres.'
 }
 if(c[k]&&!c[k].includes(v))return 'Substitua o valor anterior por uma opção da lista.'
 const options=c['ajuda:'+k]
 if(options){
   const a=split(v)
   if(a.some(x=>!options.includes(x)))return 'Remova o valor inválido e escolha uma opção da lista.'
   if(new Set(a).size!==a.length)return 'Remova a opção repetida.'
   if(a.length>1&&a.some(x=>x.startsWith('SEM ')))return 'A opção «Sem» deve ficar isolada.'
   if(k==='Músculos secundários'&&a.some(x=>split(d['Músculos principais']).includes(x)))return 'Remova os músculos já indicados como principais.'
 }
 return ''
}
export {missing,clinical,none,conditions,actions,title,split,parse}
export type {Fields,Choices}
