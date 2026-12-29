"use client";
import Link from "next/link";
import {ChevronRight} from "lucide-react";
import {Resource,date,short} from "../Resource";
import {money,count} from "../catalog";
type Order={reference:string;day:string;names:string;items:number;status:string;total:number};
export default function Page(){
  return <Resource<Order[]> path="orders">{orders=>orders.length?orders.map(o=>
    <Link key={o.reference} href={"/commandes/"+o.reference} className="panel record">
      <div className="grow">
        <small>Commande {short(o.reference)} · {date(o.day)}</small>
        <h3>{o.names}</h3>
        <small>{count(o.items,"article")}</small>
      </div>
      <span className="pill">{o.status}</span><strong>{money(o.total)}</strong><ChevronRight size={18}/>
    </Link>):<div className="empty"><h2>Vous n’avez pas encore commandé.</h2><Link href="/">Découvrir la boutique</Link></div>}</Resource>;
}
