"use client";
import {useEffect,useState,ReactNode} from "react";
import {api,describe} from "./api";
import {Skeleton} from "./Shop";

export function Resource<T>({path,id,children}:{path:string;id?:string;children:(data:T,update:(v:T)=>void)=>ReactNode}){
  const [data,set]=useState<T>();
  const [error,fail]=useState("");
  const [retry,attempt]=useState(0);
  useEffect(()=>{
    let active=true;
    api<T>(path,id?{id}:undefined).then(v=>{if(active)set(v)}).catch(e=>{if(active)fail(describe(e))});
    return ()=>{active=false};
  },[path,id,retry]);
  if(error)return <div className="empty"><p role="alert">{error}</p>
    <button className="secondary" onClick={()=>{fail("");attempt(retry+1)}}>Réessayer</button></div>;
  if(!data)return <Skeleton/>;
  return <div className="content stack">{children(data,set)}</div>;
}

export function ItemImage({id,name}:{id:string;name:string}){
  return <div className="mini">
    {/* eslint-disable-next-line @next/next/no-img-element */}
    <img alt={name} width="76" height="64" src={"/produits/"+id+".webp"}/>
  </div>;
}
export const date=(day:string)=>new Date(day.slice(0,10)+"T00:00:00").toLocaleDateString("fr-FR",{dateStyle:"medium"});
export const short=(ref:string)=>ref.startsWith("NC-")?ref:ref.slice(0,8).toUpperCase();
