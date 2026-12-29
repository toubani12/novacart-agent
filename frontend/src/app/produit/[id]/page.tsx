"use client";
import {useState} from "react";
import {useParams} from "next/navigation";
import Link from "next/link";
import {ChevronLeft} from "lucide-react";
import {useShop} from "../../Shop";
import {categories,details,money} from "../../catalog";
import {Add,Quantity} from "../../Cart";
import {useCart} from "../../CartState";
import {Favorite} from "../../Favorites";
import {Viewer} from "../../Viewer";
import {ProductCard} from "../../ProductCard";

export default function ProductPage(){
  const {id}=useParams<{id:string}>();
  const {products}=useShop();
  const {quantity,pending,enabled}=useCart();
  const [qty,change]=useState(1);
  const p=products.find(item=>item.id===id);
  if(!p)return <div className="empty">Article introuvable<Link href="/">Retour à la boutique</Link></div>;
  const {category,description,features}=details(p);
  const similar=products.filter(item=>item.id!==id&&details(item).category===category);
  const left=p.stock-quantity(id);
  const n=Math.max(1,Math.min(left,qty));
  return <div className="content">
    <Link className="inline back" href="/"><ChevronLeft size={17}/>Retour à la boutique</Link>
    <div className="detail panel">
      <Viewer product={p} key={id}/>
      <div className="info">
        <div className="line"><span className="seller">{categories[category]}</span><Favorite product={p}/></div>
        <h2>{p.name}</h2><strong>{money(p.price)}</strong>
        <p>{description}</p>
        <ul>{features.split(" · ").map(f=><li key={f}>{f}</li>)}</ul>
        <div className="line"><span>Vendu par <b>{p.seller}</b></span>
          <span className="pill">{p.stock?p.stock+" en stock":"Épuisé"}</span></div>
        {enabled&&<div className="inline">
          <Quantity name={p.name} value={n} max={left} change={change} disabled={pending}/>
          <Add product={p} n={n}/>
        </div>}
        {quantity(id)>0&&<Link className="seller" href="/panier">Dans mon panier · {quantity(id)}</Link>}
      </div>
    </div>
    <h2>Produits similaires</h2>
    <div className="grid similar">{similar.map(other=><ProductCard key={other.id} product={other}/>)}</div>
  </div>;
}
