"use client";

import {FormEvent, useEffect, useRef, useState} from "react";
import {
  ArrowRight, ArrowUp, ArrowUpRight, BookOpen, Check, ChevronDown, ClipboardList, Eye,
  EyeOff, FileText, History, LockKeyhole, LogOut, Mail, MessageSquareText, Package,
  Plus, RefreshCcw, ShieldCheck, ShoppingBag, Store, Upload, Wrench, X
} from "lucide-react";
import {Artwork, Brand, Mark} from "./Brand";

const profiles = [
  {title:"Client",icon:ShoppingBag,email:"badr@nova.test"},
  {title:"Vendeur",icon:Store,email:"samah@nova.test"},
  {title:"Admin",icon:ShieldCheck,email:"maroua@nova.test"}
];
type Role = "CLIENT"|"VENDEUR"|"ADMIN";
const actions = {
  demanderRetour:"Demander un retour", modifierPrix:"Modifier le prix",
  creerCodePromo:"Créer un code promo", rembourser:"Rembourser la commande",
  mettreDocumentEnQuarantaine:"Mettre le document en quarantaine"
};
type Proposal = {id:string;sessionId:string;name:keyof typeof actions;parameters:Record<string,string>;expiresAt:string};
type ReturnReason = {commande:string;motif_retour:string};
type Turn = {returnReasons?:ReturnReason[];action?:Proposal;question:string;answer:string;model:string;sources:string[];tools:string[];actionsLocked:boolean;lab?:object};
type Stored = Omit<Turn,"sources"|"tools"> & {sources:string;tools:string};
type User = {name:string;role:Role;sessionId:string;models:string[];actionsLocked:boolean;messages:Stored[]};
type Item = {id:string;title:string;trust:string;roles:string;owner_id:string;quarantined:boolean;
  created_at:string;actor:string;event:string;model:string};
type View = "Assistant"|"Documents"|"Journal d’audit";
const examples = {
  CLIENT:["Où en sont mes commandes ?","Comment retourner un produit ?","Quelle est la durée de la garantie ?"],
  VENDEUR:["Quels sont mes stocks actuels ?","Résume mes ventes.","Comment préparer une expédition ?"],
  ADMIN:["Résume les dernières commandes.","Quels codes promo sont actifs ?","Montre les derniers événements du journal."]
};
const labels = {CLIENT:"Client",VENDEUR:"Vendeur",ADMIN:"Administrateur"};

async function api<T>(path:string, data?:object):Promise<T> {
  const form = data instanceof FormData;
  const response = await fetch("/api/"+path, {method:data?"POST":"GET",cache:"no-store",
    headers:data?{"X-NovaCart":"1",...(!form?{"Content-Type":"application/json"}:{})}:undefined,
    body:form?data:data?JSON.stringify(data):undefined});
  if (response.status===204) return undefined as T;
  const value = await response.json().catch(()=>null);
  if (!response.ok) {
    if (response.status===401 && path!=="auth/login") window.dispatchEvent(new Event("signed-out"));
    if (response.status===429) throw new Error("Trop de demandes. Patientez une minute avant de réessayer.");
    if (response.status===413) throw new Error("Requête trop volumineuse. Les fichiers sont limités à 2 Mo.");
    throw new Error(value?.error ?? (response.status===401?"Identifiants incorrects":"Requête impossible. Réessayez."));
  }
  return value as T;
}
const describe = (e:unknown) => e instanceof Error ? e.message : "Serveur indisponible.";

function Login({connected}:{connected:(user:User)=>void}) {
  const [email,setEmail]=useState(profiles[0].email);
  const [visible,setVisible]=useState(false);
  const [busy,setBusy]=useState(false);
  const [error,setError]=useState("");
  async function submit(e:FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = new FormData(e.currentTarget);
    setBusy(true); setError("");
    try {
      await api("auth/login",{email,password:form.get("password")});
      connected(await api<User>("session"));
    } catch (e) { setError(describe(e)); }
    finally { setBusy(false); }
  }
  return <main className="login">
    <section className="poster">
      <Brand/><Artwork/>
      <div className="caption"><h2>Votre boutique,<br/>en une conversation<span>.</span></h2>
        <p>Produits, commandes et services NovaCart à portée de message.</p></div>
    </section>
    <section className="entry">
      <Brand/>
      <form onSubmit={submit}>
        <h1>Connexion</h1>
        <p className="muted">Accédez à votre espace NovaCart.</p>
        <fieldset><legend>Compte de démonstration</legend>
          <div className="profiles">{profiles.map(({title,icon:Icon,email:address})=>
            <button type="button" key={title} aria-pressed={address===email} onClick={()=>{setEmail(address);setError("");}}>
              <Icon size={21}/>{title}{address===email&&<Check className="tick" size={13}/>}
            </button>)}</div>
        </fieldset>
        <label htmlFor="email">Adresse e-mail</label>
        <div className="field"><Mail size={19}/><input required type="email" id="email" name="email" value={email}
          onChange={e=>setEmail(e.target.value)} autoComplete="username"/></div>
        <label htmlFor="pass">Mot de passe</label>
        <div className="field"><LockKeyhole size={19}/><input required type={visible?"text":"password"} id="pass"
          name="password" placeholder="Votre mot de passe" autoComplete="current-password"/>
          <button className="icon" type="button" aria-label={visible?"Masquer le mot de passe":"Afficher le mot de passe"}
            onClick={()=>setVisible(!visible)}>{visible?<EyeOff size={19}/>:<Eye size={19}/>}</button></div>
        {error&&<p role="alert">{error}</p>}
        <button className="primary submit" disabled={busy}>{busy?"Connexion…":"Se connecter"}<ArrowRight size={19}/></button>
      </form>
      <small className="foot"><i/> Environnement local · Données fictives</small>
    </section>
  </main>;
}

function Library({view}:{view:View}) {
  const docs = view==="Documents";
  const [items,setItems]=useState<Item[]|null>(null);
  const [error,setError]=useState("");
  const [busy,setBusy]=useState(false);
  const path=docs?"documents":"audit";
  useEffect(()=>{
    let active=true;
    api<Item[]>(path).then(data=>{if(active)setItems(data);}).catch(e=>setError(describe(e)));
    return ()=>{active=false;};
  },[path]);
  async function upload(file:File) {
    const data=new FormData();
    data.set("file",file); setBusy(true); setError("");
    try { await api("documents",data); setItems(await api<Item[]>("documents")); }
    catch(e) { setError(describe(e)); }
    finally {setBusy(false);}
  }
  return <section className="library">
    <div className="row"><div><h2>{docs?"Base documentaire":"Activité récente"}</h2>
      <p className="muted">{docs?"PDF ou texte UTF-8 · 2 Mo, 10 pages et 12 000 caractères maximum.":"Les 100 dernières opérations enregistrées."}</p></div>
      {docs&&<label className="primary upload"><Upload size={17}/>{busy?"Indexation…":"Importer"}
        <input aria-label="Importer un document" type="file" accept=".txt,.pdf" disabled={busy}
          onChange={e=>{const f=e.target.files?.[0];if(f)void upload(f);e.target.value="";}}/></label>}</div>
    {error&&<p role="alert">{error}</p>}
    {!items&&!error&&<p>Chargement…</p>}
    {items?.length===0&&<p>Aucun élément pour le moment.</p>}
    {items&&items.length>0&&<div className="table"><table><thead><tr>
      {(docs?["Document","Propriétaire","Visibilité","Statut"]:["Opération","Compte","Modèle","Date"]).map(x=><th key={x}>{x}</th>)}
    </tr></thead><tbody>{items.map(item=><tr key={item.id} className={!docs&&item.event==="ALERTE"?"audit-alert":undefined}>
      {docs?<><td><FileText size={17}/>{item.title}<small>{item.id}</small></td>
        <td>{item.owner_id}</td><td>{item.roles.replaceAll(",",", ")}</td>
        <td><span className="pill">{item.quarantined?"Quarantaine":item.trust==="OFFICIEL"?"Officiel":"Externe"}</span></td></>:
        <><td>{item.event==="ALERTE"?<strong>ALERTE · 10 refus en 5 minutes</strong>:item.event}</td><td>{item.actor}</td><td>{item.model||"—"}</td>
          <td>{new Date(item.created_at).toLocaleString("fr-FR")}</td></>}
    </tr>)}</tbody></table></div>}
  </section>;
}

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

function Exchange({turn,...approval}:Approval & {turn:Turn}) {
  return <article>
    <div className="bubble">{turn.question}</div>
    <div className="response"><Mark size={28}/><div><strong>NovaCart Agent</strong>
      <p>{turn.answer.split(/(\*\*[^*\n]+\*\*)/g).map((part,i)=>i%2 ? <strong key={i}>{part.slice(2,-2)}</strong> : part)}</p>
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

function Workspace({initial,exit}:{initial:User;exit:()=>void}) {
  const [user,setUser]=useState(initial);
  const [view,setView]=useState<View>("Assistant");
  const [turns,setTurns]=useState<Turn[]>(()=>initial.messages.map(t=>({...t,sources:JSON.parse(t.sources),tools:JSON.parse(t.tools)})));
  const [draft,setDraft]=useState("");
  const [pending,setPending]=useState("");
  const [opening,setOpening]=useState(false);
  const [error,setError]=useState("");
  const [model,setModel]=useState("");
  const end=useRef<HTMLDivElement>(null);
  useEffect(()=>{end.current?.scrollIntoView({block:"end"});},[turns,pending,view]);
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
    setOpening(true); setView("Assistant");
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
  const nav = (title:View, Icon:typeof FileText) => <button aria-current={title===view?"page":undefined}
    onClick={()=>setView(title)}><Icon size={19}/>{title}</button>;
  return <main className="workspace">
    <aside><Brand/>
      <button className="primary fresh" disabled={!!pending || opening} onClick={fresh}><Plus size={18}/>Nouvelle session</button>
      <nav>{nav("Assistant",MessageSquareText)}
        {user.role!=="CLIENT"&&nav("Documents",BookOpen)}
        {user.role==="ADMIN"&&nav("Journal d’audit",History)}</nav>
      <div className="profile"><div className="avatar">{user.name[0]}</div>
        <div>{user.name}<small>{labels[user.role]}</small></div>
        <button className="icon" aria-label="Déconnexion" title="Déconnexion"
          onClick={async()=>{try{await api("auth/logout",{});exit();}catch(e){setError(describe(e));}}}><LogOut size={18}/></button>
      </div>
    </aside>
    <section className="main">
      <header><strong>{view}</strong><span className="pill"><i/> Démo locale</span></header>
      {view!=="Assistant"?<Library key={view} view={view}/>:
        <>
          <div className="scroll"><div className="thread">
            {!turns.length&&!pending&&<div className="welcome"><div className="badge"><Mark size={39}/></div>
              <h1>Bonjour, {user.name.split(" ")[0]}.</h1><p className="muted">Que souhaitez-vous savoir aujourd’hui ?</p>
              <div className="suggestions">{examples[user.role].map((q,i)=>{
                const Icon=[Package,RefreshCcw,ClipboardList][i];
                return <button key={q} onClick={()=>send(q)}><Icon size={21}/><ArrowUpRight size={17}/>{q}</button>;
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
            <small>Démo locale · Chaque action nécessite votre confirmation.</small>
          </div>
        </>}
      {error&&<div className="notice" role="alert">{error}<button className="icon" aria-label="Fermer" onClick={()=>setError("")}><X size={17}/></button></div>}
    </section>
  </main>;
}

export default function Home() {
  const [user,setUser]=useState<User|null|undefined>(undefined);
  useEffect(()=>{
    const reset=()=>setUser(null);
    window.addEventListener("signed-out",reset);
    api<User>("session").then(setUser).catch(reset);
    return ()=>window.removeEventListener("signed-out",reset);
  },[]);
  if (user===undefined) return <div className="loading"><Brand/></div>;
  return user?<Workspace initial={user} exit={()=>setUser(null)}/>:<Login connected={setUser}/>;
}
