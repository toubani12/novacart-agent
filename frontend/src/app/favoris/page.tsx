"use client";
import Link from "next/link";
import {useShop,Skeleton} from "../Shop";
import {ProductCard} from "../ProductCard";
import {useFavorites} from "../Favorites";
export default function Page(){
  const {products}=useShop();
  const ids=useFavorites()?.ids;
  if(!ids)return <Skeleton/>;
  return <div className="content">{ids.length?<div className="grid">
    {products.filter(p=>ids.includes(p.id)).map(p=><ProductCard product={p} key={p.id}/>)}
  </div>:<div className="empty"><h2>Retrouvez vos coups de cœur ici</h2>
    <p>Utilisez le cœur sur les produits pour les garder en favoris.</p><Link href="/">Parcourir les produits</Link></div>}</div>;
}
