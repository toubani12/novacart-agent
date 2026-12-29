"use client";
import {useState} from "react";
import {useParams} from "next/navigation";
import Link from "next/link";
import {ChevronLeft} from "lucide-react";
import {api,describe} from "../../api";
import {Resource,ItemImage,date,short} from "../../Resource";
import {money} from "../../catalog";

type Line={id:string;product:string;name:string;seller:string;quantity:number;amount:number;status:string;refunded:number;
  total:number;shipping:number;ordered_on:string;recipient:string;street:string;city:string;slot:string;reason:string|null};
const stages=["En préparation","En transit","Livrée"];

function Return({line,done}:{line:Line;done:(reason:string)=>void}){
  const [open,show]=useState(false);
  const [reason,edit]=useState("");
  const [pending,busy]=useState(false);
  const [error,fail]=useState("");
  if(line.reason)return <p className="returned">Retour demandé · {line.reason}</p>;
  if(line.status!=="Livrée")return null;
  if(!open)return <button className="secondary" onClick={()=>show(true)}>Demander un retour</button>;
  return <form className="form" onSubmit={async e=>{
    e.preventDefault();busy(true);
    try{await api("orders/return",{id:line.id,reason});done(reason)}
    catch(e){fail(describe(e))}
    finally{busy(false)}
  }}>
    <label>Motif du retour<input required maxLength={300} value={reason} onChange={e=>edit(e.target.value)}/></label>
    {error&&<p role="alert">{error}</p>}
    <div className="line">
      <button type="button" disabled={pending} onClick={()=>show(false)}>Annuler</button>
      <button className="primary" disabled={pending||!reason.trim()}>Envoyer la demande</button>
    </div>
  </form>;
}
export default function Page(){
  const {id}=useParams<{id:string}>();
  return <Resource<Line[]> key={id} path="orders/detail" id={id}>{(lines,update)=>{
    const first=lines[0];
    return <>
      <Link className="inline back" href="/commandes"><ChevronLeft size={17}/>Toutes mes commandes</Link>
      <div className="line"><h2>Commande {short(id)}</h2><small>{date(first.ordered_on)}</small></div>
      {lines.map(l=><section className="panel order" key={l.id}>
        <div className="record"><ItemImage id={l.product} name={l.name}/>
          <div className="grow"><h3>{l.name} × {l.quantity}</h3><small>{l.seller} · {l.id}</small></div>
          <div><strong>{money(l.amount)}</strong>{l.refunded>0&&<small>Remboursé · {money(l.refunded)}</small>}</div>
        </div>
        <ol className="tracking" aria-label={"Suivi de "+l.name}>{stages.map((s,i)=>
          <li key={s} aria-current={s===l.status?"step":undefined} className={i<=stages.indexOf(l.status)?"passed":""}>{s}</li>)}</ol>
        <Return line={l} done={reason=>update(lines.map(row=>l===row?{...l,reason}:row))}/>
      </section>)}
      <section className="panel totals">
        {first.recipient&&<>
          <strong>Adresse de livraison</strong>
          <p>{first.recipient} · {first.street}, {first.city} · {first.slot}</p>
          <div className="line">Livraison<strong>{first.shipping?money(first.shipping):"Offerte"}</strong></div>
        </>}
        <div className="line">Total TTC<strong>{money(first.total)}</strong></div>
        <small>Paiement à la livraison, démonstration</small>
      </section>
    </>;
  }}</Resource>;
}
