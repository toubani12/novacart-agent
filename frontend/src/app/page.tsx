"use client";
import {useState} from "react";
import {Search,LayoutGrid,Headphones,Keyboard,Monitor,ChevronDown} from "lucide-react";
import {categories,details,count,normalize} from "./catalog";
import {ProductCard} from "./ProductCard";
import {useShop} from "./Shop";

export default function Boutique(){
  const {products}=useShop();
  const [query,search]=useState("");
  const [category,select]=useState(0);
  const [seller,choose]=useState("");
  const [stock,availability]=useState("");
  const [sort,order]=useState("");
  const sellers=Array.from(new Set(products.map(p=>p.seller)));
  const results=products.filter(p=>(!category||category===details(p).category)&&(!seller||seller===p.seller)
    &&(!stock||!!p.stock===(stock==="oui"))
    &&normalize([p.name,p.seller,details(p).features].join(" ")).includes(normalize(query)));
  if(sort)results.sort((a,b)=>sort==="nom"?a.name.localeCompare(b.name,"fr"):(sort==="prix"?1:-1)*(a.price-b.price));
  return <div className="content">
    <div className="heading"><h2>Catégories en 3D</h2><span>{count(products.filter(p=>p.stock>0).length,"article")} en stock</span></div>
    <div className="categories">{categories.map((name,i)=>{
      const Icon=[LayoutGrid,Headphones,Keyboard,Monitor][i];
      return <button className="panel" key={name} onClick={()=>select(i)} aria-pressed={category===i}>
        <span className="tile"><Icon size={25}/></span><span>{name}
          <small>{count(products.filter(p=>!i||details(p).category===i).length,"article")}{!i&&" · "+count(sellers.length,"vendeur")}</small>
        </span></button>
    })}</div>
    <div className="toolbar">
      <label className="search"><Search size={18}/><input type="search" maxLength={100} aria-label="Rechercher un article" placeholder="Rechercher un article…" value={query} onChange={e=>search(e.target.value)}/></label>
      <label><select aria-label="Vendeur" value={seller} onChange={e=>choose(e.target.value)}><option value="">Tous les vendeurs</option>{sellers.map(s=><option key={s}>{s}</option>)}</select><ChevronDown/></label>
      <label><select aria-label="Disponibilité" value={stock} onChange={e=>availability(e.target.value)}><option value="">Disponibilité</option><option value="oui">En stock</option><option value="non">Épuisé</option></select><ChevronDown/></label>
      <label><select aria-label="Trier les articles" value={sort} onChange={e=>order(e.target.value)}><option value="">Trier par</option><option value="prix">Prix croissant</option><option value="desc">Prix décroissant</option><option value="nom">Nom de A à Z</option></select><ChevronDown/></label>
    </div>
    <div className="results" role="status">{count(results.length,"résultat")}</div>
    <div className="grid">{results.map(p=><ProductCard product={p} key={p.id}/>)}</div>
    {!results.length&&<div className="empty"><h3>Aucun article trouvé</h3>
      <button className="primary" onClick={()=>{search("");select(0);choose("");availability("");order("")}}>Effacer les filtres</button></div>}
  </div>;
}
