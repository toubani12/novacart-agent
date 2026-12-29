"use client";
import {createContext,ReactNode,useContext,useEffect,useState} from "react";
import {Heart} from "lucide-react";
import {api,describe} from "./api";
import {Product} from "./catalog";
import {useCart} from "./CartState";

type Context={ids?:string[];pending:boolean;toggle:(id:string)=>void};
const Favorites=createContext<Context|undefined>(undefined);
export const useFavorites=()=>useContext(Favorites);
export function FavoritesProvider({children}:{children:ReactNode}){
  const {enabled,fail}=useCart();
  const [ids,set]=useState<string[]>();
  const [pending,busy]=useState(false);
  useEffect(()=>{
    if(enabled)api<string[]>("favorites").then(set).catch(e=>fail(describe(e)));
  },[enabled,fail]);
  async function toggle(product:string){
    if(!ids||pending)return;
    busy(true);
    try{set(await api<string[]>("favorites",{product,saved:!ids.includes(product)}))}
    catch(e){fail(describe(e))}
    finally{busy(false)}
  }
  return <Favorites.Provider value={enabled?{ids,pending,toggle}:undefined}>{children}</Favorites.Provider>;
}
export function Favorite({product:p}:{product:Product}){
  const state=useFavorites();
  if(!state)return null;
  const saved=state.ids?.includes(p.id);
  const label=saved?"Retirer "+p.name+" des favoris":"Ajouter "+p.name+" aux favoris";
  return <button aria-label={label} title={label} aria-pressed={!!saved} disabled={!state.ids||state.pending}
    className="heart" onClick={()=>state.toggle(p.id)}>
    <Heart size={18} fill={saved?"currentColor":"none"}/>
  </button>;
}
