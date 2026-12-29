"use client";
import {useState} from "react";
import Link from "next/link";
import {CircleCheck} from "lucide-react";
import {Basket,EmptyCart} from "../Cart";
import {useCart} from "../CartState";
import {normalize} from "../catalog";
import {Skeleton} from "../Shop";

const steps=["Adresse","Livraison","Récapitulatif"];
export default function Checkout(){
  const [step,next]=useState(0);
  const [address,edit]=useState({recipient:"",street:"",city:"",slot:"Matin"});
  const [receipt,done]=useState("");
  const {checkout,pending,basket}=useCart();
  if(receipt)return <div className="content empty">
    <CircleCheck size={42}/><h2>Commande confirmée</h2>
    <p>Référence {receipt.slice(0,8).toUpperCase()} · Aucun débit réel.</p>
    <Link href={"/commandes/"+receipt}>Suivre ma commande</Link>
    <Link href="/">Continuer mes achats</Link>
  </div>;
  if(!basket)return <Skeleton/>;
  if(!basket.lines.length)return <EmptyCart/>;
  const local=["rabat","casablanca","mohammedia"].includes(normalize(address.city));
  return <div className="content checkout">
    <ol>{steps.map((s,i)=><li key={s} aria-current={i===step?"step":undefined}>{i+1}. {s}</li>)}</ol>
    <form onSubmit={async e=>{
      e.preventDefault();
      if(step<2)next(step+1);
      else {const id=await checkout(address);if(id)done(id)}
    }}>
      {step===0?<div className="panel form">
        <h2>Adresse de livraison</h2>
        {([["recipient","Nom complet",100,"name"],["street","Rue et numéro",200,"street-address"],["city","Ville",80,"address-level2"]] as const).map(([key,label,max,auto])=>
          <label key={key}>{label}<input autoComplete={auto} required maxLength={max} pattern=".*\S.*" value={address[key]}
            onChange={e=>edit({...address,[key]:e.target.value})}/></label>)}
      </div>:step===1?<div className="panel form">
        <h2>Livraison standard</h2>
        <p>À {address.city} sous {local?"2 à 4":"3 à 6"} jours ouvrés.</p>
        <p>30 MAD · Offerte à partir de 700 MAD.</p>
        <label>Créneau souhaité<select value={address.slot} onChange={e=>edit({...address,slot:e.target.value})}>
          <option>Matin</option><option>Après-midi</option></select></label>
      </div>:<>
        <div className="panel form"><h2>Vérifiez votre commande</h2>
          <p>{address.recipient} · {address.street}, {address.city} · {address.slot}</p>
          <p>Paiement à la livraison, démonstration. Aucun débit ni envoi réel.</p>
        </div>
        <Basket review/>
      </>}
      <div className="line">
        {step>0?<button className="secondary" type="button" disabled={pending} onClick={()=>next(step-1)}>Retour</button>:<Link href="/panier">Retour au panier</Link>}
        <button className="primary" type="submit" disabled={pending||basket.lines.some(l=>l.quantity>l.stock)}>{step===2?"Confirmer la commande":"Continuer"}</button>
      </div>
    </form>
  </div>;
}
