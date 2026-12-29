"use client";
import {createContext,useContext,useEffect,useState,ReactNode,useCallback} from "react";
import Link from "next/link";
import {usePathname,useRouter} from "next/navigation";
import {Heart,Package,ChartColumn,Boxes,Truck,BookOpen,History,LogOut,ShoppingBag,MessageSquareText,Store} from "lucide-react";
import {api,describe,labels,User} from "./api";
import {Product} from "./catalog";
import {Brand} from "./Brand";
import {Conversation} from "./Assistant";
import {CartProvider} from "./CartState";
import {CartButton} from "./Cart";
import {FavoritesProvider} from "./Favorites";
import {Login} from "./Login";

type Context = {user:User; products:Product[]; reload:()=>void};
const StoreContext=createContext<Context|null>(null);
export function useShop(){
  const value=useContext(StoreContext);
  if(!value)throw new Error("Boutique indisponible.");
  return value;
}

export function Shop({children,connected}:{children:ReactNode;connected:boolean}){
  const router=useRouter();
  const [user,setUser]=useState<User|null|undefined>(connected?undefined:null);
  useEffect(()=>{
    const reset=()=>{setUser(null);router.replace("/")};
    window.addEventListener("signed-out",reset);
    if(connected) api<User>("session").then(setUser).catch(reset);
    return ()=>window.removeEventListener("signed-out",reset);
  },[connected,router]);
  if(user===undefined)return <Skeleton/>;
  if(!user)return <Login connected={setUser}/>;
  return <Workspace user={user} exit={()=>{setUser(null);router.replace("/")}}>{children}</Workspace>;
}

export function Skeleton(){
  return <div className="skeleton" role="status" aria-label="Chargement en cours">
    {Array.from({length:6},(_,i)=><div key={i}/>)}
  </div>;
}

function Workspace({children,user,exit}:{children:ReactNode;user:User;exit:()=>void}){
  const path=usePathname();
  const [products,setProducts]=useState<Product[]>();
  const [error,setError]=useState("");
  const reload=useCallback(()=>{
    api<Product[]>("catalog").then(setProducts).catch(e=>setError(describe(e)));
  },[]);
  useEffect(reload,[reload]);
  const nav=[
    {href:"/",title:"Boutique",icon:Store},
    ...user.role==="CLIENT"?[
      {href:"/panier",title:"Mon panier",icon:ShoppingBag},
      {href:"/commandes",title:"Mes commandes",icon:Package},
      {href:"/favoris",title:"Favoris",icon:Heart}
    ]:[],
    ...user.role==="VENDEUR"?[
      {href:"/vendeur",title:"Mes produits",icon:Boxes},
      {href:"/ventes",title:"Mes ventes",icon:Truck}
    ]:[],
    ...user.role==="ADMIN"?[{href:"/tableau",title:"Tableau de bord",icon:ChartColumn}]:[],
    {href:"/assistant",title:"Assistant",icon:MessageSquareText},
    ...user.role!=="CLIENT"?[{href:"/documents",title:"Documents",icon:BookOpen}]:[],
    ...user.role==="ADMIN"?[{href:"/audit",title:"Journal d’audit",icon:History}]:[]
  ];
  const compact:Record<string,string>={"/panier":"Panier","/commandes":"Commandes","/vendeur":"Produits","/ventes":"Ventes","/tableau":"Tableau","/audit":"Audit","/documents":"Documents"};
  const active=nav.find(n=>n.href===(path.startsWith("/produit/")?"/":path.startsWith("/commandes/")?"/commandes":path))||(user.role==="CLIENT"&&path==="/commande"?{href:"/commande",title:"Commande"}:null);
  return <CartProvider enabled={user.role==="CLIENT"} reload={reload}>
  <FavoritesProvider><StoreContext.Provider value={{user,products:products??[],reload}}>
  <Conversation><div className="workspace">
    <aside><Link href="/"><Brand/></Link>
      <nav aria-label="Menu principal">{nav.map(({href,title,icon:Icon})=>
        <Link key={href} href={href} aria-current={active?.href===href?"page":undefined}><Icon size={20}/><span className="wide">{title}</span><span className="compact">{compact[href]??title}</span></Link>)}</nav>
      <div className="profile"><div className="avatar">{user.name[0]}</div>
        <div>{user.name}<small>{labels[user.role]}</small></div>
        <button className="icon" aria-label="Déconnexion" title="Déconnexion"
          onClick={async()=>{try{await api("auth/logout",{});exit();}catch(e){setError(describe(e));}}}><LogOut size={18}/></button>
      </div>
    </aside>
    <main className="main">
      <header><div className="inline"><h1>{active?.title??"Boutique"}</h1>
        <span className="pill"><i/> Démonstration</span></div><CartButton/></header>
      {error&&<p role="alert">{error} <button onClick={()=>{setError("");reload()}}>Réessayer</button></p>}
      {!active?<div className="empty"><Link href="/">Revenir à la boutique</Link></div>
        :!products?<Skeleton/>:children}
    </main>
  </div>
  </Conversation></StoreContext.Provider></FavoritesProvider></CartProvider>;
}
