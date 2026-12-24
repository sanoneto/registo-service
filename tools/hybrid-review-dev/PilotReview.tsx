import ReviewPlans from './ReviewPlans';
import {issue} from './technicalOptions';
import {TechnicalFields} from './TechnicalFields';
import {questions,videoNotes,technicalNotes} from './reviewQueues';
import {useEffect,useRef,useState} from 'react';
import {isAxiosError} from 'axios';
import api from '../../services/api';
import './PilotReview.css';

type Decision='Aprovada'|'Corrigida'|'Rejeitada';
type EventRow={revision:number;status:Decision;time:string;note:string;reviewer:string;changed:string[]};
type Card={unresolved?:boolean;locked?:string;choices?:Record<string,string[]>;evidence?:string;sha:string;priority:string;batch:string;media:string;id:number;prod:number|null;reviewKey:string;task:string;original:string;group:string;prior:string;ref:string;state:string;
    fields:Record<string,string>;refs:Record<string,string>;revision:number;status:Decision|'Pendente';history:EventRow[]};
const path='/api/review30';
const verbs:Record<Decision,string>={Aprovada:'Aprovar ficha',Corrigida:'Guardar correção',Rejeitada:'Rejeitar'};
function failure(error:unknown){
    const status=isAxiosError(error)?error.response?.status:0;
    if(status===409)return 'Esta ficha mudou noutra sessão. Recarregue e reveja a nova versão antes de decidir.';
    if(status===401||status===403)return 'Sessão inválida ou sem permissão. Volte a entrar como especialista.';
    if(status===422&&isAxiosError(error)&&typeof error.response?.data?.field==='string')return 'Reveja o campo '+error.response.data.field+'. Decisão não guardada.';
    if(status===422)return 'Verifique os campos e a justificação. A decisão não foi guardada.';
    return 'Não foi possível confirmar a gravação. Verifique a ligação e atualize a página antes de repetir.';
}
const initialQueue:string='';
function inQueue(r:Card,q:string){
    if(q==='esclarecer')return Boolean(questions[r.id]);
    if(q==='tecnica')return Boolean(technicalNotes[r.id]);
    if(q==='criticos')return [205,328,479].includes(r.id);
    if(q==='p1')return r.priority==='P1';
    if(q==='divergentes')return ['Incompatível','Provável incompatibilidade','Título divergente','Bloqueado'].includes(r.media);
    return true;
}
export default function PilotReview(){
    const [cards,setCards]=useState<Card[]>([]);
    const [current,select]=useState(0);
    const [draft,setDraft]=useState<Record<string,string>>({});
    const [note,setNote]=useState('');
    const [message,setMessage]=useState('');
    const [error,setError]=useState('');
    const [busy,setBusy]=useState(false);
    const [decision,setDecision]=useState<Decision|null>(null);
    const modal=useRef<HTMLDialogElement>(null);
    const saving=useRef(false);
    const heading=useRef<HTMLHeadingElement>(null);
    const [filters,filter]=useState({priority:'',batch:'',status:'',media:'',query:'',queue:initialQueue});
    const matches=(r:Card,f=filters)=> inQueue(r,f.queue)&&(!f.priority||r.priority===f.priority)&&(!f.batch||r.batch===f.batch)&&(!f.status||r.status===f.status)&&(!f.media||r.media===f.media)&&
      (!f.query||[String(r.id),r.reviewKey,r.original].some(s=>s.toLowerCase().includes(f.query.trim().toLowerCase())));
    const visible=cards.filter(r=>matches(r));
    const card=cards[current];
    const dirty=!!card&&Object.keys(draft).some(k=>draft[k]!==card.fields[k]);
    useEffect(()=>{
        if(busy||decision)return;
        let active=true;
        async function sync(){
            try{
                const {data}=await api.get<Card[]>(path);
                if(!active||saving.current)return;
                if(!card){
                    const first=data.findIndex(r=>inQueue(r,initialQueue));
                    const pending=data.findIndex(r=>inQueue(r,initialQueue)&&r.status==='Pendente'&&r.priority==='P1'&&!!r.choices);
                    const index=pending<0?Math.max(0,first):pending;
                    select(index);setDraft(data[index].fields);setCards(data);setError('');
                }else if(cards.some((v,i)=>data[i].revision>v.revision)){
                    if(data[current].revision!==card.revision){
                        if(dirty||note){setError('Há uma versão mais recente. Copie as suas alterações antes de recarregar.');return}
                        setDraft(data[current].fields);
                    }
                    setCards(data);setMessage('Decisões atualizadas a partir do registo de DEV.');setError('');
                }
            }catch{if(active)setError('Não foi possível atualizar as decisões. Verifique a sessão de especialista e recarregue a página.')}
        }
        if(!card)void sync();
        window.addEventListener('focus',sync);
        window.addEventListener('pageshow',sync);
        return ()=>{active=false;window.removeEventListener('focus',sync);window.removeEventListener('pageshow',sync)};
    },[card,cards,current,busy,decision,dirty,note]);
    if(!card)return <p role="status">{error||'A carregar as decisões…'}</p>;
    function scroll(){
        requestAnimationFrame(()=>{
            heading.current?.closest('.p10')?.querySelector('nav [aria-pressed=true]')?.scrollIntoView({block:'nearest'});
            heading.current?.focus({preventScroll:true});heading.current?.scrollIntoView({block:'start'});
        });
    }
    function change(i:number){
        if((dirty||note)&&!window.confirm('Descartar alterações por guardar?'))return;
        select(i);setDraft(cards[i].fields);setNote('');setError('');setMessage('');scroll();
    }
    function setFilter(key:keyof typeof filters,value:string){
        if((dirty||note)&&!window.confirm('Descartar alterações por guardar?'))return;
        const f={...filters,[key]:value};
        if(key==='queue')Object.assign(f,{priority:'',batch:'',status:'',media:'',query:''});
        if(key==='priority')f.batch='';
        filter(f);const index=cards.findIndex(r=>matches(r,f));
        if(index!==-1){select(index);setDraft(cards[index].fields)}
        else setDraft(card.fields);
        setError('');setMessage('');setNote('');
    }
    function ask(value:Decision){
        if(saving.current||decision)return;
        setMessage('');setError('');
        if(Object.values(draft).some(v=>!v.trim())){setError('Preencha todos os campos da ficha antes de continuar.');return}
        if(value==='Aprovada'&&card.unresolved){setError('A identidade DEV ainda não foi confirmada.');return}
        if(card.choices&&value!=='Rejeitada'){
            for(const [i,k] of Object.keys(draft).entries()){
                const msg=issue(k,draft,card.choices,card.locked)
                if(msg&&(value==='Aprovada'||(draft[k]!==card.fields[k]&&draft[k]!=='POR DEFINIR'))){
                    setError(k+' · '+msg)
                    const field=document.getElementById('tech-'+i)
                    field?.focus();field?.scrollIntoView({block:'center'})
                    return
                }
            }
        }
        setDecision(value);modal.current?.showModal();
    }
    async function save(){
        if(!decision||saving.current||!note.trim())return;
        saving.current=true;setBusy(true);
        try{
            const {data}=await api.post<Card>(path+'/'+card.id,{revision:card.revision,fields:draft,note:note.trim(),status:decision,confirmed:true});
            if(data.id!==card.id||data.revision!==card.revision+1||data.status!==decision)throw Error('revision');
            const updated=cards.map(r=>r.id===data.id?data:r);
            let next=current;
            for(const status of ['Pendente','Corrigida']){
                for(let offset=1;offset<updated.length;offset++){
                    const i=(current+offset)%updated.length;
                    if(updated[i].status===status&&matches(updated[i])){next=i;break}
                }
                if(next!==current)break
            }
            if(!matches(updated[next])){
                const first=updated.findIndex(v=>matches(v));
                if(first>=0)next=first;
            }
            setCards(updated);select(next);setDraft(updated[next].fields);setNote('');
            setMessage('Ficha #'+card.reviewKey+' · '+data.status+' · versão '+data.revision+' guardada.'+
                (next!==current?' A mostrar · #'+updated[next].reviewKey:!updated.some(r=>r.status==='Pendente')?' Não há fichas pendentes.':''));
        }catch(e){setError(failure(e))}
        finally{saving.current=false;setBusy(false);modal.current?.close();setDecision(null);scroll()}
    }
    const totals=['Aprovada','Corrigida','Rejeitada','Pendente'];
    const notice=error?<p role="alert">{error}</p>:message?<p role="status">{message}</p>:null;
    return <section className="p10" aria-label="Revisão profissional">
        <header><small>PROACT · DEV PRIVADO · HYBRID V2 · COBERTURA</small><h2>Revisão profissional · cobertura</h2><ReviewPlans/>
        <p>Gravação direta em PostgreSQL DEV. A aprovação editorial não autoriza execução nem utilização de vídeo. A revisão técnica é independente do parecer editorial. P1 reúne lacunas prioritárias. P2 e P3 reúnem alternativas. Filtre por lote para consultar os pareceres originais. A contagem de impacto indica casos afetados, sem garantir desbloqueio.</p>
        <div className="p10-counts">{totals.map(s=><span key={s}>{s}s <b>{cards.filter(r=>r.status===s).length}</b></span>)}</div>
        <div className="p786-filter">{([['priority','Prioridade'],['batch','Lote'],['status','Estado'],['media','Vídeo']] as const).map(([key,title])=>
        <label key={key}>{title}<select disabled={busy} value={filters[key]} onChange={e=>setFilter(key,e.target.value)}>
            <option value="">Todos</option>{[...new Set(cards.filter(x=>key!=='batch'||!filters.priority||x.priority===filters.priority).map(x=>x[key]))].sort().map(v=><option key={v}>{v}</option>)}
        </select></label>)}
        <label>Pesquisar<input type="search" value={filters.query} disabled={busy} placeholder="Nome ou ID" onChange={e=>setFilter('query',e.target.value)}/></label></div>
        <p>{visible.length} de {cards.length} entradas · {cards.filter(c=>c.choices&&c.priority==='P1'&&c.status!=='Aprovada'&&c.status!=='Rejeitada').length} prioridades técnicas por decidir</p></header>
        {visible.length===0&&<p>{message||'Sem fichas para os filtros atuais.'}</p>}
        <div className="p10-grid" style={!visible.length?{display:"none"}:undefined}><nav>{cards.map((r,i)=>matches(r)&&<button type="button" disabled={busy} key={r.id} aria-pressed={i===current} onClick={()=>change(i)}>
            {i+1}. {r.original}<small>{r.batch} · {r.reviewKey} · {r.status}</small></button>)}</nav>
        <article><h3 tabIndex={-1} ref={heading}>{card.original} · {card.reviewKey} · {card.status}</h3>{notice}<p>{card.task}</p><p>Referência {card.reviewKey} · {card.group} · versão {card.revision}</p>
        {technicalNotes[card.id]&&<aside data-review="technical"><strong>Proposta técnica · revisão profissional pendente</strong>
            {technicalNotes[card.id].map(([label,body])=><p key={label}><b>{label}</b> · {body}</p>)}
            <small>Notas separadas da ficha. Aprovar a ficha não incorpora estas notas. Para aplicar alterações, edite os campos e registe uma correção. Vídeos sujeitos a revisão e licenciamento.</small>
        </aside>}
        {questions[card.id]&&!technicalNotes[card.id]&&<p data-review="question"><strong>Esclarecer antes de decidir</strong> · {questions[card.id]}</p>}
        {videoNotes[card.id]&&<aside data-review="video"><strong>Triagem audiovisual · DEV</strong><p>{videoNotes[card.id][0]}</p>
          {videoNotes[card.id].slice(1).map(url=><p key={url}><a href={url} target="_blank" rel="noopener noreferrer">{url.startsWith('https://gymvisual.com/')?'GymVisual · verificar variante e adquirir licença antes de usar':'YouTube · consultar sem reutilizar'}</a></p>)}</aside>}
        <p>{card.prior}</p>
        <p>Confirme a variante e a execução. A aprovação não substitui a validação do vídeo ou a avaliação do praticante.</p>
        <p>{card.batch} · {card.media} · {card.state}</p><p>{card.fields['Análise do vídeo']}</p><p>{card.ref}</p>
        {card.sha?<Clip key={card.id} id={card.id}/>:/^https:\/\/(www\.)?(youtube\.com|youtu\.be)\//.test(card.ref)?<a href={card.ref} target="_blank" rel="noreferrer">Ver referência no YouTube</a>:null}
        {card.choices&&<p>Escolha uma ou mais opções e use × para remover. Complete os campos assinalados. Guarde as correções antes de aprovar numa revisão separada.</p>}
        {card.evidence&&<details open><summary>Dados de origem e requisitos</summary><p style={{whiteSpace:'pre-line'}}>{card.evidence.split(/Campos por definir|Separe códigos/)[0]}</p><p>As opções abaixo são propostas de codificação. Confirme a variante, o material, as limitações e os pré-requisitos. A avaliação individual de potência e a autorização audiovisual são independentes.</p></details>}
        {card.choices?<TechnicalFields draft={draft} choices={card.choices} locked={card.locked} busy={busy} onEdit={(k,v)=>{setDraft({...draft,[k]:v});setMessage('');setError('')}}/>:Object.entries(draft).map(([k,v])=><label key={k}>{k}
            <textarea disabled={busy} maxLength={1500} rows={Math.min(7,Math.max(2,Math.ceil(v.length/53)))} value={v} onChange={e=>{setDraft({...draft,[k]:e.target.value});setMessage('')}}/></label>)}
        <details><summary>Referências e âmbito</summary><p>As fontes enquadram o movimento e a triagem. As adaptações e a aplicação das fases requerem avaliação individual.</p>
            {Object.entries(card.refs).map(([k,v])=><p key={k}><a href={v} target="_blank" rel="noreferrer">{k}</a></p>)}</details>
        <details key={card.id+'-'+card.revision}><summary>Histórico de decisões ({card.history.length})</summary>
            {card.history.map(v=><p key={v.revision}>v{v.revision} · {v.status} · {new Date(v.time).toLocaleString('pt-PT')} · especialista {v.reviewer.slice(0,8)}<br/>{v.note}
                {v.changed.length>0&&<><br/>Campos alterados · {v.changed.join(', ')}</>}</p>)}
        </details>
        <h3>{card.status} · revisão editorial</h3>
        {dirty&&<p>Guarde a correção antes de aprovar ou rejeitar.</p>}
        {error&&<p role="alert">{error}</p>}
        <div className="p10-actions">{(Object.keys(verbs) as Decision[]).map(value=>
            <button type="button" key={value} disabled={busy||(value==='Corrigida'?!dirty:dirty||value===card.status)} onClick={()=>ask(value)}>{verbs[value]}</button>)}</div>
        <dialog ref={modal} aria-labelledby="p10-title" onCancel={e=>{if(saving.current)e.preventDefault();else setDecision(null)}}>
          <h3 id="p10-title">{decision&&verbs[decision]} · {card.reviewKey}?</h3>
          <p>{card.original}</p><p>{card.status} → {decision} · versão {card.revision+1}</p>
          <p>Esta decisão fica no histórico do piloto DEV. Não será publicada.</p>
          <label>Justificação obrigatória, sem dados pessoais<textarea maxLength={600} rows={3} disabled={busy} value={note} onChange={e=>setNote(e.target.value)}/></label>
          <div className="p10-actions"><button type="button" disabled={busy} onClick={()=>{modal.current?.close();setDecision(null)}}>Cancelar</button>
          <button type="button" disabled={busy||!note.trim()} onClick={save}>{busy?'A guardar…':decision==='Aprovada'?'Confirmar aprovação':decision==='Corrigida'?'Confirmar correção':'Confirmar rejeição'}</button></div>
        </dialog>
        </article></div></section>;
}
function Clip({id}:{id:number}){
    const [src,setSrc]=useState('');
    const [error,setError]=useState(false);
    useEffect(()=>()=>{if(src)URL.revokeObjectURL(src)},[src]);
    return src?<video controls playsInline src={src}/>:<button type="button" onClick={()=>api.get(path+'/video/'+id,{responseType:'blob'}).then(r=>setSrc(URL.createObjectURL(r.data))).catch(()=>setError(true))}>{error?'Indisponível · tentar de novo':'Ver vídeo local'}</button>
}
