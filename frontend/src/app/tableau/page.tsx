"use client";
import {CircleCheck} from "lucide-react";
import {Product,money} from "../catalog";
import {Resource,ItemImage} from "../Resource";

type Dashboard={revenue:number;orders:number;active:number;low:Product[]};
export default function Page(){
  return <Resource<Dashboard> path="dashboard">{data=><>
    <div className="grid">
      <div className="panel metric">Ventes nettes<h2>{money(data.revenue)}</h2><small>Hors livraison, remboursements déduits</small></div>
      <div className="panel metric">Commandes<h2>{data.orders}</h2><small>{data.active} en cours</small></div>
      <div className="panel metric">Stocks faibles<h2>{data.low.length}</h2><small>Moins de 5 unités</small></div>
    </div>
    <h2>Stocks à surveiller</h2>
    {data.low.length?data.low.map(p=><div className="panel record" key={p.id}>
      <ItemImage name={p.name} id={p.id}/><div className="grow"><h3>{p.name}</h3><small>{p.seller}</small></div>
      <strong className="shortage">{p.stock} en stock</strong>
    </div>):<div className="panel record"><CircleCheck/>Tous les articles ont au moins 5 unités en stock.</div>}
  </>}</Resource>;
}
