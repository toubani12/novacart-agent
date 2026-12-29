export type Product = {id:string;name:string;seller:string;price:number;stock:number};
export const categories = ["Tout voir","Audio & Son","Claviers & PC","Studio & Visio"];
const profiles:Record<string,[number,string,string]> = {
  P01:[1,"Sans fil · Réduction de bruit","Un casque enveloppant aux coussinets souples, pour écouter vos morceaux préférés au calme."],
  P02:[1,"Bluetooth 360° · Autonomie 18 h","Une enceinte nomade en tissu qui diffuse le son dans toutes les directions."],
  P03:[3,"Condensateur USB-C · Voix HD","Orientez le micro sur son socle pour enregistrer une voix claire au bureau ou en studio."],
  P04:[1,"Sans fil · Boîtier compact","Deux écouteurs discrets et leur étui de charge à glisser dans une poche."],
  P05:[1,"Audio de bureau · Basses profondes","Une barre compacte à placer sous votre écran pour donner du relief aux films et aux jeux."],
  P06:[2,"Mécanique 75 % · Touches tactiles","Un clavier au format réduit qui laisse plus de place à la souris et garde les touches de fonction."],
  P07:[3,"Moniteur 4K · Bords ultra-fins","Un grand écran sur socle pour retoucher des images ou afficher plusieurs fenêtres côte à côte."],
  P08:[2,"Ergonomique · Capteur 8K","Une souris aux courbes douces avec molette crantée pour les travaux de précision."],
  P09:[3,"4K HDR · Cache de confidentialité","Une caméra à fixer au-dessus du moniteur pour des appels vidéo détaillés, même en contre-jour."],
  P10:[2,"USB-C · HDMI et lecteur de cartes","Rassemblez écran, périphériques et cartes mémoire sur une station compacte en aluminium."],
};
export function details(p:Product) {
  const [category,features,description]=profiles[p.id]??[0,"",""];
  return {category, features, description};
}
export const money=(amount:number)=>amount.toLocaleString("fr-FR",{maximumFractionDigits:2})+" MAD";
export const normalize=(s:string)=>s.toLowerCase().normalize("NFD").replace(/\p{M}/gu,"").replace(/[^a-z0-9]+/g," ").trim();
export const count=(n:number,word:string)=>n+" "+word+(n===1?"":"s");
