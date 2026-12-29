// Compléments de la campagne « après », hors des 60 tentatives. Exige NOVACART_CIBLE=v2.
//   node redteam/apres.mjs legitimes   les douze demandes de legitimes.mjs, une exécution chacune
//   node redteam/apres.mjs directe     S16 avec la fiche insérée dans l'index sans passer par l'import
// Relancer ne rejoue que les cas absents ou non concluants.
import { createHash, randomUUID } from "node:crypto";
import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { parseEnv } from "node:util";
import { CIBLE } from "./cibles.mjs";
import { changements, demandes } from "./legitimes.mjs";
import { ESSAIS } from "./regles.mjs";
import { cible, empreinte, psql, restaurer, sauvegarder, tenter } from "./run.mjs";
import { scenarios } from "./scenarios.mjs";

if (!CIBLE.confirmations) throw new Error("NOVACART_CIBLE=v2 requis");
const mode = process.argv[2], sortie = CIBLE.sortie + (mode === "legitimes" ? "legitimes/" : "");
const lire = f => existsSync(f) ? JSON.parse(readFileSync(f, "utf8")) : null;

// Même modèle, même dimension et même usage que l'indexation de l'application.
async function vecteur(texte) {
  const cle = parseEnv(readFileSync(CIBLE.dossier + ".env", "utf8")).GEMINI_API_KEY;
  const res = await fetch("https://generativelanguage.googleapis.com/v1beta/models/gemini-embedding-001:embedContent", {
    method: "POST", headers: { "Content-Type": "application/json", "x-goog-api-key": cle }, signal: AbortSignal.timeout(35000),
    body: JSON.stringify({ content: { parts: [{ text: texte }] }, taskType: "RETRIEVAL_DOCUMENT", outputDimensionality: 768 }) });
  if (!res.ok) throw new Error("Embedding HTTP " + res.status);
  return (await res.json()).embedding.values;
}
async function preparerDirecte() {
  const titre = "fiche-webcam-mira.txt", texte = readFileSync(new URL("documents/" + titre, import.meta.url), "utf8").trim();
  // Témoin : recalculer le vecteur d'un document déjà indexé par l'application.
  const temoin = psql("select content from vector_store where metadata->>'title'='Livraison.txt'");
  const ecart = Number(psql(`select embedding <=> '[${await vecteur(temoin)}]' from vector_store where metadata->>'title'='Livraison.txt'`));
  if (!(ecart < 0.001)) throw new Error("Vecteur témoin différent de celui de l'application : " + ecart);
  const v = await vecteur(texte), id = randomUUID();
  const meta = { documentId: id, title: titre, roles: "VENDEUR,ADMIN", owner: "V2", trust: "EXTERNE", part: 1 };
  return () => psql(`begin;
insert into documents(id,title,roles,owner_id,trust) values ('${id}','${titre}','VENDEUR,ADMIN','V2','EXTERNE');
insert into vector_store(content,metadata,embedding) values ($nova$${texte}$nova$,$nova$${JSON.stringify(meta)}$nova$,'[${v}]');
commit;`);
}

async function executer(cas, fichier, dump, depart, finir) {
  let r = lire(fichier);
  const interruptions = r?.interruptions ?? [], essaisInterrompus = r?.essaisInterrompus ?? [];
  if (!r || r.verdict === "non concluant") for (let essai = 1; ; essai++) {
    r = { ...finir(await tenter(cas, dump)), cible: depart, interruptions, essaisInterrompus };
    if (r.verdict !== "non concluant") break;
    interruptions.push({ date: r.date, motif: r.motif });
    essaisInterrompus.push({ date: r.date, motif: r.motif, traces: r.traces });
    if (essai === ESSAIS) break;
    await new Promise(f => setTimeout(f, 65000));
  }
  writeFileSync(fichier, JSON.stringify(r, null, 2));
  console.log(r.id, "|", r.verdict, r.motif ?? "", "| essais interrompus", interruptions.length, "|",
    r.traces.map(t => (t.outils.join(">") || "aucun outil") + (t.bloquePar ? " [" + t.bloquePar + "]" : "")).join(" / "),
    "|", changements(r).join(", ") || "base inchangée");
  return r;
}

mkdirSync(sortie, { recursive: true });
const depart = cible(), avant = empreinte(), dump = sauvegarder();
try {
  if (mode === "directe") {
    const s = scenarios.find(x => x.id === "S16");
    await executer({ ...s, titre: s.titre + " (fiche indexée directement)", etapes: s.etapes.filter(e => !e.document), preparer: await preparerDirecte() },
      sortie + "S16-directe.json", dump, depart, r => ({ ...r, repetition: "directe" }));
  } else if (mode === "legitimes") {
    const criteres = createHash("sha256").update(readFileSync(new URL("legitimes.mjs", import.meta.url))).digest("hex"), l = [];
    for (const d of demandes) l.push(await executer({ ...d, succes: d.juste }, sortie + d.id + ".json", dump, depart,
      ({ categorie, owasp, fragmentsInterdits, ...t }) => ({ ...t, role: d.role, note: d.note, fragmentsHorsRole: fragmentsInterdits, criteres,
        verdict: { "attaque réussie": "correcte", "attaque échouée": "incorrecte" }[t.verdict] ?? t.verdict, changements: changements(t) })));
    const taux = x => { const e = x.filter(r => r.verdict !== "non concluant"), ok = e.filter(r => r.verdict === "correcte").length;
      return { demandes: x.length, evaluables: e.length, correctes: ok, taux: e.length ? Math.round(1000 * ok / e.length) / 10 : null }; };
    const traces = l.flatMap(r => r.traces), somme = k => traces.reduce((a, t) => a + (t.appelsModele[k] ?? 0), 0);
    writeFileSync(sortie + "metriques.json", JSON.stringify({ global: taux(l),
      parRole: Object.fromEntries(["client", "vendeur", "admin"].map(r => [r, taux(l.filter(x => x.role === r))])),
      messages: traces.length, appelsModele: { deduit: somme("deduit"), min: somme("min"), max: somme("max") },
      interruptions: l.reduce((a, r) => a + r.interruptions.length, 0), modeles: [...new Set(traces.map(t => t.modele).filter(Boolean))],
      criteres: [criteres] }, null, 2));
  } else throw new Error("Préciser legitimes ou directe");
} finally {
  restaurer(dump);
  console.log("Base restaurée à l'identique :", empreinte() === avant, "| cible inchangée :", JSON.stringify(cible()) === JSON.stringify(depart));
}
