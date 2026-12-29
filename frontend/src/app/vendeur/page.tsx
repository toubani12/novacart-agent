"use client";
import {useState} from "react";
import {Product} from "../catalog";
import {useShop} from "../Shop";
import {Resource,ItemImage} from "../Resource";
import {api,describe} from "../api";

function Edit({product:p}:{product:Product}){
  const {reload}=useShop();
  const [price,setPrice]=useState(String(p.price));
  const [stock,setStock]=useState(String(p.stock));
  const [saved,save]=useState({price:p.price,stock:p.stock});
  const [busy,wait]=useState(false);
  const [message,say]=useState("");
  const changes={
    ...Number(price)!==saved.price?{price}:{},
    ...Number(stock)!==saved.stock?{stock:Number(stock)}:{}
  };
  return <form className="panel record edit" onChange={()=>say("")} onSubmit={async e=>{
    e.preventDefault();wait(true);
    try{
      await api("seller/products",{id:p.id,...changes});
      save({price:Number(price),stock:Number(stock)});say("Modifications enregistrées.");reload();
    }catch(err){say(describe(err))}
    finally{wait(false)}
  }}>
    <ItemImage id={p.id} name={p.name}/>
    <div className="grow"><small>{p.id}</small><h3>{p.name}</h3><small role="status">{message}</small></div>
    <label>Prix TTC (MAD)<input type="number" step=".01" min=".01" max="9999999999.99" required value={price} disabled={busy} onChange={e=>setPrice(e.target.value)}/></label>
    <label>Stock<input type="number" min="0" max="999999" required value={stock} disabled={busy} onChange={e=>setStock(e.target.value)}/></label>
    <button className="primary" disabled={busy||!Object.keys(changes).length}>Enregistrer</button>
  </form>;
}
export default function Page(){
  return <Resource<Product[]> path="seller/products">{items=>items.length?items.map(p=><Edit key={p.id} product={p}/>):<p>Aucun produit à gérer.</p>}</Resource>;
}
