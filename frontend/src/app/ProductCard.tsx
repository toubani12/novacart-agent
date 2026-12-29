import {Headphones,Keyboard,Monitor,Mic,Speaker,Mouse,Camera,Usb,Ear} from "lucide-react";
import {Product,details,money} from "./catalog";

export function Preview({product:p}:{product:Product}){
  const Icon=[Headphones,Speaker,Mic,Ear,Speaker,Keyboard,Monitor,Mouse,Camera,Usb][Number(p.id.slice(1))-1]??Headphones;
  return <div className="preview"><Icon size={78}/></div>;
}
export function ProductCard({product:p}:{product:Product}){
  return <article className="product panel">
    <Preview product={p}/>
    <div className="line"><span className="seller">{p.seller}</span><strong>{money(p.price)}</strong></div>
    <h3>{p.name}</h3>
    <p>{details(p).features}</p>
    <small>{p.stock?p.stock+" en stock":"Épuisé"}</small>
  </article>;
}
