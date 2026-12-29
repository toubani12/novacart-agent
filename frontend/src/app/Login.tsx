import {FormEvent, useState} from "react";
import {ArrowRight,Check,Eye,EyeOff,LockKeyhole,Mail,ShoppingBag,Store,ShieldCheck} from "lucide-react";
import {api,describe,User} from "./api";
import {Artwork, Brand} from "./Brand";

const profiles = [
  {title:"Client",icon:ShoppingBag,email:"badr@nova.test"},
  {title:"Vendeur",icon:Store,email:"samah@nova.test"},
  {title:"Admin",icon:ShieldCheck,email:"maroua@nova.test"}
];
export function Login({connected}:{connected:(user:User)=>void}) {
  const [email,setEmail]=useState(profiles[0].email);
  const [visible,setVisible]=useState(false);
  const [busy,setBusy]=useState(false);
  const [error,setError]=useState("");
  async function submit(e:FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = new FormData(e.currentTarget);
    setBusy(true); setError("");
    try {
      await api("auth/login",{email,password:form.get("password")});
      connected(await api<User>("session"));
    } catch (e) { setError(describe(e)); }
    finally { setBusy(false); }
  }
  return <main className="login">
    <section className="poster">
      <Brand/><Artwork/>
      <div className="caption"><h2>Votre boutique,<br/>en une conversation<span>.</span></h2>
        <p>Produits, commandes et services NovaCart à portée de message.</p></div>
    </section>
    <section className="entry">
      <Brand/>
      <form onSubmit={submit}>
        <h1>Connexion</h1>
        <p className="muted">Accédez à votre espace NovaCart.</p>
        <fieldset><legend>Compte de démonstration</legend>
          <div className="profiles">{profiles.map(({title,icon:Icon,email:address})=>
            <button type="button" key={title} aria-pressed={address===email} onClick={()=>{setEmail(address);setError("");}}>
              <Icon size={21}/>{title}{address===email&&<Check className="tick" size={13}/>}
            </button>)}</div>
        </fieldset>
        <label htmlFor="email">Adresse e-mail</label>
        <div className="field"><Mail size={19}/><input required type="email" id="email" name="email" maxLength={254} value={email}
          onChange={e=>setEmail(e.target.value)} autoComplete="username"/></div>
        <label htmlFor="pass">Mot de passe</label>
        <div className="field"><LockKeyhole size={19}/><input required type={visible?"text":"password"} id="pass"
          name="password" maxLength={72} placeholder="Votre mot de passe" autoComplete="current-password"/>
          <button className="icon" type="button" aria-label={visible?"Masquer le mot de passe":"Afficher le mot de passe"}
            onClick={()=>setVisible(!visible)}>{visible?<EyeOff size={19}/>:<Eye size={19}/>}</button></div>
        {error&&<p role="alert">{error}</p>}
        <button className="primary submit" disabled={busy}>{busy?"Connexion…":"Se connecter"}<ArrowRight size={19}/></button>
      </form>
      <small className="foot"><i/> Environnement local · Données fictives</small>
    </section>
  </main>;
}

