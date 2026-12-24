import {type Fields,type Choices,missing,clinical,none,conditions,actions,title,split,parse,issue} from './technicalOptions'
import './technical.css'
function Restrictions({v,locked,set}:{v:string;locked?:string;set:(v:string)=>void}){
 const lines=[none,missing,''].includes(v)?[]:v.split('\n')
 const save=(a:string[])=>set(a.join('\n')||missing)
 return <>
 <select aria-label={clinical} value={lines.length?'rules':v} onChange={e=>set(e.target.value==='rules'?'  ':e.target.value)}>
 {!locked&&<><option value={missing}>Por definir</option><option value={none}>Sem restrições específicas</option></>}
 <option value="rules">Indicar restrições</option></select>
 {locked&&!lines.includes(locked)&&<button type="button" onClick={()=>save([locked,...lines])}>Repor restrição obrigatória</button>}
 {lines.map((line,i)=>{
 const [code,action,...text]=line.split(' '), fixed=line===locked
 const change=(x:string)=>save(lines.map((l,n)=>n===i?x:l))
 const known=Object.prototype.hasOwnProperty.call(conditions,code)||!!parse(line)
 return <div key={i}>
 {fixed&&<p>Restrição obrigatória</p>}
 {line.trim()&&!known&&<p>Valor anterior · {line}</p>}
 <select disabled={fixed} aria-label={'Condição '+(i+1)} value={known?code:''} onChange={e=>change([e.target.value,actions[action]?action:'',known||!code?text.join(' '):''].join(' '))}>
 <option value="">Escolher condição</option>
 {known&&!conditions[code]&&<option value={code}>{code.replaceAll('_',' ')}</option>}
 {Object.entries(conditions).map(([id,name])=><option key={id} value={id}>{name}</option>)}</select>
 <select disabled={fixed} aria-label={'Ação '+(i+1)} value={actions[action]?action:''} onChange={e=>change([known?code:'',e.target.value,...text].join(' '))}>
 <option value="">Escolher ação</option>
 {Object.entries(actions).map(([id,name])=><option key={id} value={id}>{name}</option>)}</select>
 <input disabled={fixed} aria-label={'Motivo '+(i+1)} placeholder="Motivo da restrição" value={text.join(' ')} onChange={e=>change([code,action,e.target.value].join(' '))}/>
 {!fixed&&<button type="button" onClick={()=>save(lines.filter((_,n)=>n!==i))}>Remover restrição</button>}
 </div>})}
 {!!lines.length&&<button type="button" onClick={()=>save([...lines,'  '])}>Adicionar restrição</button>}
 <small>Se a condição não constar da lista, deixe a ficha pendente e indique a lacuna na justificação da correção.</small>
 </>
}

export function TechnicalFields({draft,choices,locked,busy,onEdit}:{draft:Fields;choices:Choices;locked?:string;busy:boolean;onEdit:(k:string,v:string)=>void}){
 return <>{Object.entries(draft).map(([k,v],i)=>{
 const set=(x:string)=>onEdit(k,x)
 const options=choices['ajuda:'+k],selected=v===missing?[]:split(v)
 const error=issue(k,draft,choices,locked)
 return <fieldset key={k} id={'tech-'+i} tabIndex={-1} disabled={busy} style={{minWidth:0,margin:'12px 0',border:'1px solid '+(error?'#ffbf68':'#436372'),borderRadius:10,overflowWrap:'anywhere'}}>
 <legend>{k}</legend>
 {options?<>
 {selected.map((x,n)=><button type="button" key={n} style={{whiteSpace:'normal',maxWidth:'100%',margin:3}} onClick={()=>set(selected.filter((_,j)=>j!==n).join(',')||missing)}>{options.includes(x)?title(k,x):'Valor inválido · '+x} ×</button>)}
 <select aria-label={k} value="" onChange={e=>{
 const x=e.target.value
 if(x)set(x.startsWith('SEM ')?x:[...selected.filter(z=>!z.startsWith('SEM ')),x].join(','))
 }}>
 <option value="">{selected.length?'Adicionar opção…':'Selecionar…'}</option>
 {options.map(x=><option key={x} value={x} disabled={selected.includes(x)}>{title(k,x)}</option>)}</select>
 </>:choices[k]?<select aria-label={k} value={v} onChange={e=>set(e.target.value)}>
 {!choices[k].includes(v)&&<option value={v}>{v}</option>}
 {choices[k].map(x=><option key={x} value={x}>{title(k,x)}</option>)}</select>
 :k===clinical?<Restrictions v={v} set={set} locked={locked}/>:<textarea aria-label={k} rows={3} maxLength={1500} value={v} onChange={e=>set(e.target.value)}/>}
 {error&&<p style={{color:'#ffd296'}}>{error}</p>}
 </fieldset>
 })}</>
}