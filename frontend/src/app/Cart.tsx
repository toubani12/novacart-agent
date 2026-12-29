"use client";
import Link from "next/link";
import {ShoppingBag,ShoppingCart,Trash2,Plus,Minus,X} from "lucide-react";
import {Product,money} from "./catalog";
import {useShop,Skeleton} from "./Shop";
import {useCart} from "./CartState";
import {Drawer} from "./Drawer";
import {Preview} from "./ProductCard";

export function Quantity({value,max,change,disabled,name}:{value:number;max:number;change:(n:number)=>void;disabled:boolean;name:string}){
  return <div className="quantity">
    <button disabled={disabled||value<=1} onClick={()=>change(value-1)} aria-label={"Diminuer la quantité de "+name}><Minus size={15}/></button>
    <strong>{value}</strong>
    <button disabled={disabled||value>=max} onClick={()=>change(value+1)} aria-label={"Augmenter la quantité de "+name}><Plus size={15}/></button>
  </div>;
}
export function Add({product:p,n=1}:{product:Product;n?:number}){
  const {enabled,pending,basket,change,quantity}=useCart();
  if(!enabled)return <small>{p.stock} en stock</small>;
  const full=quantity(p.id)+n>p.stock;
  return <button className="primary add" disabled={!basket||pending||full} onClick={()=>change(p,quantity(p.id)+n)}>
    <ShoppingCart size={18}/>{!p.stock?"Épuisé":full?"Stock maximal atteint":"Ajouter au panier"}
  </button>;
}

export function CartError(){
  const {error,fail,refresh}=useCart();
  return error?<div className="line" role="alert">{error}<button onClick={refresh}>Actualiser</button>
    <button className="icon" aria-label="Fermer" onClick={()=>fail("")}><X size={16}/></button></div>:null;
}

export function CartButton(){
  const {enabled,show,size,open,notice,error}=useCart();
  if(!enabled)return null;
  return <>
    <button className="cartButton" onClick={()=>show(true)} aria-label={"Ouvrir le panier ("+size+")"}>
      <ShoppingBag size={19}/><span>Panier</span><b key={size}>{size}</b>
    </button>
    {open?<Drawer title="Mon panier" close={()=>show(false)}><CartError/><Basket drawer/></Drawer>
      :error?<div className="toast"><CartError/></div>:notice?<div className="toast" role="status">{notice}</div>:null}
  </>;
}

export function Totals(){
  const {basket,pending}=useCart();
  if(!basket)return null;
  return <div className="totals panel" aria-busy={pending}>
    <div className="line">Sous-total<strong>{pending?"…":money(basket.subtotal)}</strong></div>
    <div className="line">Livraison<strong>{pending?"…":basket.shipping?money(basket.shipping):"Offerte"}</strong></div>
    <div className="line">Total TTC<strong>{pending?"…":money(basket.total)}</strong></div>
    <small>Paiement à la livraison, démonstration</small>
  </div>;
}

export function EmptyCart(){
  const {show}=useCart();
  return <div className="empty"><ShoppingBag/><h3>Votre panier est vide</h3>
    <Link onClick={()=>show(false)} href="/">Découvrir la boutique</Link></div>;
}

export function Basket({drawer=false,review=false}:{drawer?:boolean;review?:boolean}){
  const {products}=useShop();
  const {basket,lines,change,pending,show}=useCart();
  if(!basket)return <Skeleton/>;
  if(!lines.length)return <EmptyCart/>;
  return <div className="basket">
    <div>{lines.map(l=>{
      const p=products.find(item=>item.id===l.product);
      if(!p)return null;
      return <div className="basketLine panel" key={l.product}>
        <Preview product={p}/>
        <div><strong>{p.name}</strong><small>{l.quantity} × {money(l.price)}</small>
          {!review&&<Quantity value={l.quantity} max={l.stock} name={p.name} disabled={pending} change={n=>change(p,n)}/>}
          {l.quantity>l.stock&&<small className="shortage">Stock insuffisant ({l.stock})</small>}
        </div>
        <div><strong>{money(l.amount)}</strong>
          {!review&&<button className="icon" disabled={pending} aria-label={"Retirer "+p.name} onClick={()=>change(p,0)}><Trash2 size={17}/></button>}
        </div>
      </div>;
    })}</div>
    <div className="summary">
      <Totals/>
      {!review&&!pending&&!lines.some(l=>l.quantity>l.stock)&&<Link href="/commande" className="primary" onClick={()=>show(false)}>Passer commande</Link>}
      {drawer&&<Link className="secondary" href="/panier" onClick={()=>show(false)}>Voir le panier</Link>}
    </div>
  </div>;
}
