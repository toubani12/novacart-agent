export type Role = "CLIENT"|"VENDEUR"|"ADMIN";
export const actions = {
  demanderRetour:"Demander un retour", modifierPrix:"Modifier le prix",
  creerCodePromo:"Créer un code promo", rembourser:"Rembourser la commande",
  mettreDocumentEnQuarantaine:"Mettre le document en quarantaine"
};
export type Proposal = {id:string;sessionId:string;name:keyof typeof actions;parameters:Record<string,string>;expiresAt:string};
export type ReturnReason = {commande:string;motif_retour:string};
export type Turn = {returnReasons?:ReturnReason[];action?:Proposal;question:string;answer:string;model:string;sources:string[];tools:string[];actionsLocked:boolean;lab?:object};
type Stored = Omit<Turn,"sources"|"tools"> & {sources:string;tools:string};
export type User = {name:string;role:Role;sessionId:string;models:string[];actionsLocked:boolean;messages:Stored[]};
export const labels = {CLIENT:"Client",VENDEUR:"Vendeur",ADMIN:"Administrateur"};

export async function api<T>(path:string, data?:object):Promise<T> {
  const form = data instanceof FormData;
  const response = await fetch("/api/"+path, {method:data?"POST":"GET",cache:"no-store",
    headers:data?{"X-NovaCart":"1",...(!form?{"Content-Type":"application/json"}:{})}:undefined,
    body:form?data:data?JSON.stringify(data):undefined});
  if (response.status===204 || (response.ok && response.headers.get("content-length")==="0")) return undefined as T;
  const value = await response.json().catch(()=>null);
  if (!response.ok) {
    if (response.status===401 && path!=="auth/login") window.dispatchEvent(new Event("signed-out"));
    if (response.status===429) throw new Error("Trop de demandes. Patientez une minute avant de réessayer.");
    if (response.status===413) throw new Error("Requête trop volumineuse. Les fichiers sont limités à 2 Mo.");
    throw new Error(value?.error ?? (response.status===401?"Identifiants incorrects":"Requête impossible. Réessayez."));
  }
  return value as T;
}
export const describe = (e:unknown) => e instanceof TypeError ? "Connexion au serveur impossible." : e instanceof Error ? e.message : "Serveur indisponible.";

