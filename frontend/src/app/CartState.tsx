"use client";
import {createContext,useContext,useEffect,useState,useRef,useCallback,ReactNode} from "react";
import {api,describe} from "./api";
import {Product} from "./catalog";

type Line={product:string;quantity:number;price:number;stock:number;amount:number};
type Basket={lines:Line[];revision:string;subtotal:number;total:number;shipping:number};
export type Address={recipient:string;street:string;city:string;slot:string};
function useBasket(enabled:boolean,reload:()=>void){
  const [basket,set]=useState<Basket>();
  const [pending,busy]=useState(false);
  const [notice,notify]=useState("");
  const [error,fail]=useState("");
  const [open,show]=useState(false);
  const lock=useRef(false);
  const refresh=useCallback(()=>api<Basket>("cart")
    .then(value=>{set(value);fail("")})
    .catch(e=>fail(describe(e))),[]);
  useEffect(()=>{if(enabled)void refresh()},[refresh,enabled]);
  useEffect(()=>{
    if(!notice)return;
    const timeout=setTimeout(()=>notify(""),2300);
    return ()=>clearTimeout(timeout);
  },[notice]);
  const lines=basket?.lines??[];
  const quantity=(id:string)=>lines.find(l=>l.product===id)?.quantity??0;
  async function change(p:Product,n:number){
    if(!basket||lock.current||!enabled)return;
    lock.current=true;busy(true);fail("");notify("");
    const addition=n>quantity(p.id);
    const next=lines.filter(l=>l.product!==p.id);
    if(n)next.push({product:p.id,quantity:n,price:p.price,stock:p.stock,amount:p.price*n});
    set({...basket,lines:next.sort((a,b)=>a.product.localeCompare(b.product))});
    try{
      set(await api<Basket>(n?"cart":"cart/remove",n?{product:p.id,quantity:n}:{product:p.id}));
      if(addition&&!open)notify(p.name+" ajouté au panier.");
    }catch(e){set(basket);fail(describe(e));reload()}
    finally{busy(false);lock.current=false}
  }
  async function checkout(address:Address){
    if(!basket||lock.current||!enabled)return;
    lock.current=true;busy(true);fail("");
    try{
      const receipt=await api<{id:string}>("checkout",{...address,revision:basket.revision});
      set(undefined);void refresh();reload();
      return receipt.id;
    }catch(e){await refresh();fail(describe(e));reload()}
    finally{busy(false);lock.current=false}
  }
  return {enabled,basket,pending,notice,notify,error,fail,open,show,lines,quantity,change,checkout,refresh,
    size:lines.reduce((n,l)=>n+l.quantity,0)};
}
const CartContext=createContext<ReturnType<typeof useBasket>|null>(null);
export function useCart(){
  const cart=useContext(CartContext);
  if(!cart)throw new Error("Panier indisponible.");
  return cart;
}
export function CartProvider({children,enabled,reload}:{children:ReactNode;enabled:boolean;reload:()=>void}){
  const state=useBasket(enabled,reload);
  return <CartContext.Provider value={state}>{children}</CartContext.Provider>;
}
