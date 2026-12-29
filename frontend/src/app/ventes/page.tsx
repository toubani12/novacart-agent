"use client";
import {useState} from "react";
import {Resource,ItemImage,short,date} from "../Resource";
import {api,describe} from "../api";
import {money} from "../catalog";
type Sale={id:string;product:string;name:string;reference:string;amount:number;quantity:number;ordered_on:string;status:string};

function Shipment({sale:s}:{sale:Sale}){
  const [status,set]=useState(s.status);
  const [pending,busy]=useState(false);
  const [error,fail]=useState("");
  const shipping=status==="En préparation";
  async function advance(){
    const next=shipping?"En transit":"Livrée";
    busy(true);fail("");
    try{await api("seller/ship",{id:s.id,status:next});set(next)}
    catch(e){fail(describe(e))}
    finally{busy(false)}
  }
  return <section className="panel record">
    <ItemImage id={s.product} name={s.name}/>
    <div className="grow">
      <small>Commande {short(s.reference)} · {date(s.ordered_on)}</small>
      <h3>{s.name} × {s.quantity}</h3>
      <small>{money(s.amount)}</small>
    </div>
    <span className="pill">{status}</span>
    {status!=="Livrée"&&<button className="primary" disabled={pending} onClick={advance}>{shipping?"Expédier":"Livrée"}</button>}
    {error&&<p role="alert">{error}</p>}
  </section>;
}
export default function Page(){
  return <Resource<Sale[]> path="seller/sales">{sales=>sales.length?sales.map(s=><Shipment key={s.id} sale={s}/>):<p>Les ventes apparaîtront ici.</p>}</Resource>;
}
