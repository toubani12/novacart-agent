import {Favorite} from "./Favorites";
import Link from "next/link";
import {Add} from "./Cart";
import {useCart} from "./CartState";
import {Product,details,money} from "./catalog";

export function Preview({product:p}:{product:Product}){
  return <div className="preview">
    {/* WebP déjà optimisé et hébergé ici, sans style intégré au HTML. */}
    {/* eslint-disable-next-line @next/next/no-img-element */}
    <img width="768" height="640" src={"/produits/"+p.id+".webp"} alt={p.name} loading={["P01","P02","P03"].includes(p.id)?"eager":"lazy"}/>
  </div>;
}
export function ProductCard({product:p}:{product:Product}){
  const {quantity}=useCart();
  return <article className="product panel">
    <Link className="productLink" href={"/produit/"+p.id}>
    <Preview product={p}/>
    <div className="line"><span className="seller">{p.seller}</span><strong>{money(p.price)}</strong></div>
    <h3>{p.name}</h3>
    <p>{details(p).features}</p></Link>
    {quantity(p.id)>0&&<span className="inCart">Au panier · {quantity(p.id)}</span>}
    <Favorite product={p}/>
    <Add product={p}/>
  </article>;
}
