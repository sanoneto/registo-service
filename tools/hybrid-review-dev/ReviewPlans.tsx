import {useEffect,useState} from 'react'
import api from '../../services/api'

export default function ReviewPlans(){
 const [active,show]=useState(()=>new URLSearchParams(location.search).get('percursos')==='8')
 const [report,setReport]=useState('')
 const [failed,fail]=useState(false)
 useEffect(()=>{
  if(!active)return
  const controller=new AbortController()
  api.get('/api/review30/percursos',{signal:controller.signal}).then(({data})=>{
   if(typeof data.html!=='string')throw Error()
   if(!controller.signal.aborted)setReport(data.html)
  }).catch(()=>{if(!controller.signal.aborted)fail(true)})
  return ()=>controller.abort()
 },[active])
 return <>
 <button type="button" aria-expanded={active} onClick={()=>{fail(false);show(!active)}}>{active?'Fechar percursos':'Rever os oito percursos e os vídeos'}</button>
 {active&&(failed?<p role="alert">Não foi possível consultar os percursos. Confirme a sessão de especialista.</p>:report?
 <iframe title="Revisão dos oito percursos" sandbox="" srcDoc={report} style={{width:'100%',height:'72vh',border:'1px solid #356575',borderRadius:12,display:'block'}}/>:<p role="status">A carregar os planos…</p>)}
 </>
}
