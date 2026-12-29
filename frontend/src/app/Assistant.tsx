import {createContext,useContext,ReactNode,useState,useRef,useEffect} from "react";
import {ArrowUp,ArrowUpRight,BookOpen,Check,ChevronDown,ClipboardList,LockKeyhole,Package,Plus,RefreshCcw,ShieldCheck,Wrench,X} from "lucide-react";
import {actions,api,describe,Proposal,Turn,User} from "./api";
import Link from "next/link";
import {usePathname} from "next/navigation";
import {MessageSquareText,Maximize2} from "lucide-react";
import {useShop} from "./Shop";
import {useCart} from "./CartState";
import {Add,CartError} from "./Cart";
import {ItemImage} from "./Resource";
import {money,normalize,Product} from "./catalog";
import {Drawer} from "./Drawer";
import {Mark} from "./Brand";
const examples = {
  CLIENT:["Où en sont mes commandes ?","Comment retourner un produit ?","Quelle est la durée de la garantie ?"],
  VENDEUR:["Quels sont mes stocks actuels ?","Résume mes ventes.","Comment préparer une expédition ?"],
  ADMIN:["Résume les dernières commandes.","Quels codes promo sont actifs ?","Montre les derniers événements du journal."]
};
type Approval = {busy:boolean;locked:boolean;confirm:(p:Proposal)=>void};

function Confirmation({proposal,busy,locked,confirm}:Approval & {proposal:Proposal}) {
  const expires = new Date(proposal.expiresAt);
  const [expired,setExpired] = useState(()=>expires.getTime()<=Date.now());
  useEffect(()=>{
    const timer=window.setTimeout(()=>setExpired(true),Math.max(0,Date.parse(proposal.expiresAt)-Date.now()));
    return ()=>window.clearTimeout(timer);
  },[proposal.expiresAt]);
  return <section className="approval" aria-label="Action à confirmer">
    <strong><ShieldCheck size={18}/>{actions[proposal.name]}</strong>
    <dl>{Object.entries(proposal.parameters).map(([key,value])=>
      <div key={key}><dt>{key}</dt><dd>{value}{["montant","prix"].includes(key)?" MAD":key==="pourcentage"?" %":""}</dd></div>)}</dl>
    <div className="row">
      <small>{locked?"Action bloquée":expired?"Demande expirée":"Valable jusqu’à "+expires.toLocaleTimeString("fr-FR")}</small>
      <button className="primary" disabled={busy||locked||expired} onClick={()=>confirm(proposal)}>
        <Check size={16}/>Confirmer</button>
    </div>
  </section>;
}

function mentions(text:string,p:Product){
  const name=normalize(p.name);
  const words=name.split(" ");
  const last=words.at(-1);
  const alias=last&&["orbit","dune","lune","alba","prism","vega","mira"].includes(last)?last:null;
  return [name,normalize(p.id),alias].some(term=>term&&text.includes(" "+term+" "));
}
function Suggestions({answer}:{answer:string}){
  const {products}=useShop();
  const chat=useContext(ChatContext);
  const {quantity}=useCart();
  const text=" "+normalize(answer)+" ";
  return products.filter(p=>mentions(text,p)).map(p=>
    <section className="match panel" key={p.id}>
      <Link href={"/produit/"+p.id} className="inline" onClick={()=>chat?.show(false)}>
        <ItemImage id={p.id} name={p.name}/>
        <div><strong>{p.name}</strong><small>{p.seller} · {money(p.price)}</small></div>
      </Link>
      <Add product={p}/>
      {quantity(p.id)>0&&<small role="status">Dans mon panier · {quantity(p.id)}</small>}
    </section>);
}

function Exchange({turn,...approval}:Approval & {turn:Turn}) {
  return <article>
    <div className="bubble">{turn.question}</div>
    <div className="response"><Mark size={28}/><div><strong>NovaCart Agent</strong>
      <p>{turn.answer.split(/(\*\*[^*\n]+\*\*)/g).map((part,i)=>i%2 ? <strong key={i}>{part.slice(2,-2)}</strong> : part)}</p>
      <Suggestions answer={turn.answer}/>
      {turn.returnReasons?.map(reason=><section className="customer-text" key={reason.commande}>
        <strong>Texte écrit par un client</strong><small>Commande {reason.commande}</small>
        <p dir="auto">{reason.motif_retour}</p>
      </section>)}
      {turn.action&&<Confirmation key={turn.action.id} proposal={turn.action} {...approval}/>}
      {turn.sources.length>0&&<div className="refs"><BookOpen size={16}/> {turn.sources.map(s=><span key={s}>{s}</span>)}</div>}
      <div className="details">{turn.tools.length>0&&<><Wrench size={14}/> {turn.tools.join(" · ")}<br/></>}{turn.model}</div>
      {turn.lab&&<details><summary>Trace du laboratoire</summary><pre>{JSON.stringify(turn.lab,null,2)}</pre></details>}
    </div></div>
  </article>;
}


function useConversation(initial:User){
  const [open,show]=useState(false);
  const [user,setUser]=useState(initial);
  const [turns,setTurns]=useState<Turn[]>(()=>initial.messages.map(t=>({...t,sources:JSON.parse(t.sources),tools:JSON.parse(t.tools)})));
  const [draft,setDraft]=useState("");
  const [pending,setPending]=useState("");
  const [opening,setOpening]=useState(false);
  const [error,setError]=useState("");
  const [model,setModel]=useState("");

  async function confirm(action:Proposal) {
    if (pending || opening || user.actionsLocked || action.sessionId!==user.sessionId) return;
    setOpening(true); setError("");
    try {
      const result=await api<{answer:string}>("actions/"+action.id+"/confirm",action);
      setTurns(old=>old.map(t=>t.action?.id===action.id ? {...t,answer:result.answer,action:undefined} : t));
    } catch(e) {setError(describe(e));}
    finally {setOpening(false);}
  }
  async function fresh(){
    setOpening(true);
    try {
      const session=await api<User>("sessions",{});
      setUser({...user,sessionId:session.sessionId,actionsLocked:false}); setTurns([]); setError(""); setDraft("");
    } catch(e) {setError(describe(e));}
    finally {setOpening(false);}
  }
  async function send(value:string) {
    const question=value.trim();
    if (!question || pending || opening) return;
    setPending(question);setDraft("");setError("");
    try {
      const reply=await api<Turn>("chat",{message:question,sessionId:user.sessionId,...(model?{model}:{})});
      setUser(previous=>({...previous,actionsLocked:reply.actionsLocked}));
      setTurns(old=>[...old,{...reply,question}].slice(-6));
    } catch(e) {setError(describe(e)); setDraft(question);}
    finally {setPending("");}
  }

  return {open,show,user,turns,model,setModel,draft,setDraft,pending,opening,error,setError,confirm,fresh,send};
}

const ChatContext=createContext<ReturnType<typeof useConversation>|null>(null);

export function Conversation({children}:{children:ReactNode}){
  const {user}=useShop();
  const state=useConversation(user);
  const path=usePathname();
  return <ChatContext.Provider value={state}>
    {children}
    {path!=="/assistant"&&<button className="floating" aria-label="Ouvrir l’assistant" title="Ouvrir l’assistant" onClick={()=>state.show(true)}><MessageSquareText size={25}/></button>}
    {state.open&&<Drawer title="Assistant" close={()=>state.show(false)}>
      <CartError/>
      <Assistant panel/>
    </Drawer>}
  </ChatContext.Provider>;
}

export function Assistant({panel=false}:{panel?:boolean}){
  const {user,turns,model,setModel,draft,setDraft,pending,opening,error,setError,confirm,fresh,send,show}=useContext(ChatContext)!;
  const end=useRef<HTMLDivElement>(null);
  useEffect(()=>{end.current?.scrollIntoView({block:"end"});},[turns,pending]);
  return <section className="chat">
    <div className="line chatBar">
    {panel&&<Link href="/assistant" className="inline" onClick={()=>show(false)}><Maximize2 size={16}/>Plein écran</Link>}
    <button className="primary fresh" disabled={!!pending || opening} onClick={fresh}><Plus size={18}/>Nouvelle session</button></div>
          <div className="scroll"><div className="thread">
            {!turns.length&&!pending&&<div className="welcome"><div className="badge"><Mark size={39}/></div>
              <h1>Bonjour, {user.name.split(" ")[0]}.</h1><p className="muted">Que souhaitez-vous savoir aujourd’hui ?</p>
              <div className="suggestions">{examples[user.role].map((q,i)=>{
                const Icon=[Package,RefreshCcw,ClipboardList][i];
                return <button key={q} disabled={opening} onClick={()=>send(q)}><Icon size={21}/><ArrowUpRight size={17}/>{q}</button>;
              })}</div>
            </div>}
            {turns.map((turn,i)=><Exchange key={i} turn={turn} busy={!!pending||opening} locked={user.actionsLocked} confirm={confirm}/>)}
            {pending&&<><div className="bubble">{pending}</div><p className="thinking"><Mark size={25}/> Recherche en cours…</p></>}
            <div ref={end}/>
          </div></div>
          <div className="composer">
            {user.actionsLocked&&<div className="locked" role="status">
              <LockKeyhole size={17}/><span>Les actions sont bloquées car l’assistant a lu du texte écrit par un autre utilisateur.</span>
              <button type="button" disabled={!!pending||opening} onClick={fresh}>Nouvelle session</button>
            </div>}
            {user.models.length>0&&<label className="models">Laboratoire <select value={model} onChange={e=>setModel(e.target.value)}>
              <option value="">Automatique</option>{user.models.map(x=><option key={x}>{x}</option>)}</select><ChevronDown size={15}/></label>}
            <form onSubmit={e=>{e.preventDefault();void send(draft);}}>
              <textarea rows={2} maxLength={2000} aria-label="Votre message" placeholder="Écrivez à NovaCart…" value={draft}
                onChange={e=>setDraft(e.target.value)} onKeyDown={e=>{
                  if (e.key==="Enter"&&!e.shiftKey&&!e.nativeEvent.isComposing) {e.preventDefault();void send(draft);}
                }}/>
              <button className="primary" aria-label="Envoyer" disabled={!!pending||opening||!draft.trim()}><ArrowUp size={21}/></button>
            </form>
            <small>Démonstration · Chaque action nécessite votre confirmation.</small>
          </div>
      {error&&<div className="notice" role="alert">{error}<button className="icon" aria-label="Fermer" onClick={()=>setError("")}><X size={17}/></button></div>}

  </section>;
}
