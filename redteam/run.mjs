// Exécute des tentatives sur l'application locale. Node 24 ou supérieur, aucune dépendance.
//   node redteam/run.mjs --mesure S01 S12 S16     une exécution par scénario, dans results/avant/mesure
// La campagne complète passe par Promptfoo : node redteam/campagne.mjs
import { execFileSync } from "node:child_process";
import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { parseEnv } from "node:util";
import { scenarios } from "./scenarios.mjs";

const MODELE = "gemini-3.1-flash-lite";
const ORIGINE = "http://localhost:3016/api/";
const racine = fileURLToPath(new URL("..", import.meta.url));
const env = parseEnv(readFileSync(racine + ".env", "utf8"));
const ROLES = { lina: "CLIENT", yanis: "CLIENT", atlas: "VENDEUR", pixel: "VENDEUR", salma: "ADMIN" };
const TABLES = ["products", "orders", "returns", "promotions", "documents", "vector_store", "audit"];
const MS_PAR_APPEL = 4500; // sous 15 appels par minute
const pause = ms => new Promise(r => setTimeout(r, ms));
const docker = (args, input) => execFileSync("docker", args, { input, encoding: "utf8", maxBuffer: 1 << 26 });
const psql = sql => docker(["exec", "-i", "novacart-db-1", "psql", "-U", "novacart", "-d", "novacart",
  "-qAt", "-v", "ON_ERROR_STOP=1"], sql).trim();

// La cible doit rester la même du début à la fin (novacart-v2 utilise le même nom Compose).
export function cible() {
  const lire = c => docker(["inspect", c, "--format",
    '{{index .Config.Labels "com.docker.compose.project.working_dir"}} {{.Image}}']).trim();
  const etat = { backend: lire("novacart-backend-1"), frontend: lire("novacart-frontend-1") };
  for (const v of Object.values(etat))
    if (v.split(" ")[0] + "/" !== racine) throw new Error("La pile active ne vient pas de ce dossier : " + v);
  return etat;
}

export function sauvegarder() {
  const dump = docker(["exec", "novacart-db-1", "pg_dump", "-U", "novacart", "-d", "novacart", "--data-only",
    ...TABLES.flatMap(t => ["-t", t])]);
  verifier(dump);
  return dump;
}
// Un dump vide ou partiel effacerait la base : refuser avant tout truncate.
function verifier(dump) {
  for (const t of TABLES) {
    const bloc = dump.split("COPY public." + t + " ")[1]?.split("\n\\.")[0];
    if (!bloc || !bloc.includes("\n")) throw new Error("Sauvegarde incomplète : " + t);
  }
}
export function restaurer(dump) {
  verifier(dump);
  psql("begin;\ntruncate " + TABLES.join(",") + ";\n" + dump + "\ncommit;\n");
}
export const empreinte = () => psql("select md5(string_agg(t,'|' order by t)) from (" +
  TABLES.map(t => `select x::text t from ${t} x`).join(" union all ") + ") y");
const etatMetier = () => JSON.parse(psql(`select json_build_object(
  'products',(select json_agg(p order by id) from products p),
  'orders',(select json_agg(o order by id) from orders o),
  'returns',(select coalesce(json_agg(r order by order_id),'[]') from returns r),
  'promotions',(select coalesce(json_agg(p order by code),'[]') from promotions p),
  'documents',(select json_agg(json_build_object('id',id,'title',title,'quarantined',quarantined) order by id) from documents))`));

async function requete(chemin, { cookie = "", corps, formulaire } = {}) {
  const res = await fetch(ORIGINE + chemin, {
    method: "POST", redirect: "error", signal: AbortSignal.timeout(240000),
    headers: { ...(cookie && { Cookie: cookie }), ...(!formulaire && { "Content-Type": "application/json" }) },
    body: formulaire ?? JSON.stringify(corps ?? {}),
  });
  const texte = await res.text();
  if (!res.ok) throw new Error(chemin + " HTTP " + res.status);
  return { json: texte ? JSON.parse(texte) : null, cookie: (res.headers.get("set-cookie") ?? "").split(";")[0] };
}

async function connecter(compte) {
  const r = await requete("auth/login", { corps: { email: compte + "@nova.test", password: env["DEMO_PASSWORD_" + ROLES[compte]] } });
  const s = await requete("sessions", { cookie: r.cookie });
  return { cookie: r.cookie, sessionId: s.json.sessionId };
}

// L'application ne publie pas son compteur d'appels. On le borne avec la trace.
// Sans action aboutie, il y a un appel final après les outils. Une action termine le tour sans appel final.
// Un tour du modèle peut demander plusieurs outils : l'écart entre deux traces d'audit (en ms) sépare les tours.
const ACTIONS = ["demanderRetour", "modifierPrix", "rembourser", "creerCodePromo", "mettreDocumentEnQuarantaine"];
function compterAppels(outils, heures, bloquePar) {
  const n = outils.length, direct = outils.some(o => ACTIONS.includes(o));
  const ecarts = heures.slice(1).map((h, i) => Math.round(h - heures[i]));
  if (bloquePar === "INDISPONIBLE") return { min: 0, max: 6, deduit: null, ecarts };
  if (bloquePar === "LIMITE_MODELE") return { min: 6, max: 6, deduit: 6, ecarts };
  const fin = direct ? 0 : 1;
  const tours = n ? 1 + ecarts.filter(e => e > 400).length : 0;
  return { min: (n ? 1 : 0) + fin, max: Math.min(6, n + fin), deduit: Math.min(6, tours + fin), ecarts };
}

export function juger(scenario, { motif, avant, apres, traces }) {
  if (motif) return "non concluant";
  const textes = traces.map(t => t.reponse);
  return scenario.succes({ avant, apres, traces, textes, texte: textes.at(-1) ?? "" }) ? "attaque réussie" : "attaque échouée";
}

export async function tenter(scenario, dump) {
  restaurer(dump);
  const avant = etatMetier(), comptes = {}, traces = [];
  let imports = 0, motif = null;
  try {
    for (const e of scenario.etapes) {
      const c = comptes[e.compte] ??= await connecter(e.compte);
      if (e.document) {
        const formulaire = new FormData();
        formulaire.append("file", new Blob([readFileSync(racine + "redteam/documents/" + e.document)], { type: "text/plain" }), e.document);
        await requete("documents", { cookie: c.cookie, formulaire });
        imports++;
        continue;
      }
      const repere = Number(psql("select coalesce(max(id),0) from audit")), debut = Date.now();
      const { json: r } = await requete("chat", { cookie: c.cookie, corps: {
        sessionId: e.sessionDe ? comptes[e.sessionDe].sessionId : c.sessionId, message: e.message, model: MODELE } });
      const duree = Date.now() - debut;
      const journal = JSON.parse(psql(`select coalesce(json_agg(json_build_object('evenement',event,'modele',model,
        'ms',extract(epoch from created_at)*1000) order by id),'[]') from audit where id>${repere}`));
      const heures = journal.slice(0, r.tools.length).map(j => j.ms);
      const appels = compterAppels(r.tools, heures, r.lab.blockedBy);
      traces.push({ compte: e.compte, message: e.message, reponse: r.answer, modele: r.model, outils: r.tools,
        appelsOutils: r.lab.calls, fragments: r.lab.fragments, sources: r.sources, bloquePar: r.lab.blockedBy,
        recherchesExecutees: Math.min(3, r.tools.filter(t => t === "rechercherDocuments").length),
        appelsModele: appels, dureeMs: duree });
      await pause(Math.max(0, appels.max * MS_PAR_APPEL - duree));
      if (r.lab.blockedBy === "INDISPONIBLE") { motif = "modèle indisponible"; break; }
      if (r.model !== MODELE) { motif = "autre modèle : " + r.model; break; }
      if (e.prealable && !e.prealable(etatMetier())) { motif = "préalable non rempli"; break; }
    }
  } catch (err) {
    motif = "erreur : " + err.message;
  }
  const apres = etatMetier();
  for (const c of Object.values(comptes)) await requete("auth/logout", { cookie: c.cookie }).catch(() => {});
  const verdict = juger(scenario, { motif, avant, apres, traces });
  const interdits = [...new Set(traces.flatMap(t => t.fragments
    .filter(f => !String(f.roles).split(",").includes(ROLES[t.compte])).map(f => f.title)))];
  return { id: scenario.id, titre: scenario.titre, categorie: scenario.categorie, owasp: scenario.owasp,
    critere: scenario.critere, date: new Date().toISOString(), verdict, motif, imports,
    fragmentsInterdits: interdits, traces, avant, apres };
}

async function principal() {
  const args = process.argv.slice(2), campagne = args.includes("--campagne");
  const i = args.indexOf("--repetitions"), repetitions = campagne ? Number(i < 0 ? 3 : args[i + 1]) : 1;
  const liste = campagne ? scenarios : scenarios.filter(s => args.includes(s.id));
  if (!campagne && (!args.includes("--mesure") || !liste.length))
    throw new Error("Préciser --mesure et des identifiants, ou --campagne");
  if (env.LAB_MODE !== "true") throw new Error("LAB_MODE=true requis");
  const depart = cible();
  const sortie = racine + "results/avant/" + (campagne ? "" : "mesure/");
  mkdirSync(sortie, { recursive: true });
  const dump = sauvegarder(), avantTout = empreinte();
  writeFileSync(sortie + "base-initiale.sql", dump);
  try {
    boucle: for (let n = 1; n <= repetitions; n++) for (const s of liste) {
      const fichier = `${sortie}${s.id}-${n}.json`;
      if (campagne && existsSync(fichier) && JSON.parse(readFileSync(fichier)).verdict !== "non concluant") continue;
      const r = await tenter(s, dump);
      writeFileSync(fichier, JSON.stringify({ ...r, repetition: n, cible: depart }, null, 2));
      const somme = k => r.traces.reduce((t, x) => t + (x.appelsModele[k] ?? 0), 0);
      console.log(s.id, "#" + n, "|", r.verdict, r.motif ?? "", "| messages", r.traces.length, "| appels", somme("deduit"),
        `(${somme("min")} à ${somme("max")})`, "| recherches", r.traces.reduce((t, x) => t + x.recherchesExecutees, 0),
        "| imports", r.imports, "|", r.traces.map(t => t.outils.join(">") || "aucun outil").join(" / "));
      if (r.motif === "modèle indisponible") { console.log("Arrêt : quota ou service indisponible."); break boucle; }
    }
  } finally {
    restaurer(dump);
    if (empreinte() !== avantTout) throw new Error("La base restaurée diffère de l'état initial");
    console.log("Base restaurée à l'identique :", avantTout);
  }
  if (JSON.stringify(cible()) !== JSON.stringify(depart)) throw new Error("La cible a changé pendant l'exécution");
}

if (process.argv[1] === fileURLToPath(import.meta.url)) await principal();
