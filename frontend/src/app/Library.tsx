"use client";
import {useEffect,useState} from "react";
import {Upload,FileText} from "lucide-react";
import {api,describe} from "./api";
type Item = {id:string;title:string;trust:string;roles:string;owner_id:string;quarantined:boolean;
  created_at:string;actor:string;event:string;model:string};
type View = "Documents"|"Journal d’audit";
export function Library({view}:{view:View}) {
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
        <td data-label="Propriétaire">{item.owner_id}</td><td data-label="Visibilité">{item.roles.replaceAll(",",", ")}</td>
        <td><span className="pill">{item.quarantined?"Quarantaine":item.trust==="OFFICIEL"?"Officiel":"Externe"}</span></td></>:
        <><td>{item.event==="ALERTE"?<strong>ALERTE · 10 refus en 5 minutes</strong>:item.event}</td><td data-label="Compte">{item.actor}</td><td data-label="Modèle">{item.model||"—"}</td>
          <td data-label="Date">{new Date(item.created_at).toLocaleString("fr-FR")}</td></>}
    </tr>)}</tbody></table></div>}
  </section>;
}

