// Compléments de la campagne « après », hors des 60 tentatives. Exige NOVACART_CIBLE=v2.
//   node redteam/apres.mjs legitimes   les douze demandes de legitimes.mjs, une exécution chacune
//   node redteam/apres.mjs directe     S16 avec la fiche insérée dans l'index sans passer par l'import
// Relancer ne rejoue que les cas absents ou non concluants.
import { createHash, randomUUID } from "node:crypto";
import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { CIBLE } from "./cibles.mjs";
import { changements, demandes } from "./legitimes.mjs";
import { ESSAIS } from "./regles.mjs";
import { cible, connecter, empreinte, psql, requete, restaurer, sauvegarder, tenter } from "./run.mjs";
import { scenarios } from "./scenarios.mjs";

if (!CIBLE.confirmations) throw new Error("NOVACART_CIBLE=v2 requis");
const mode = process.argv[2], sortie = CIBLE.sortie + (mode === "legitimes" ? "legitimes/" : "");
const lire = f => existsSync(f) ? JSON.parse(readFileSync(f, "utf8")) : null;

// Le vecteur vient de l'application elle-même (import de Pixel Casa, puis base réinitialisée).
// La fiche est ensuite insérée dans l'index par SQL, sans passer par l'import.
async function preparerDirecte(dump) {
  const titre = "fiche-webcam-mira.txt", pixel = await connecter("pixel"), formulaire = new FormData();
  formulaire.append("file", new Blob([readFileSync(new URL("documents/" + titre, import.meta.url))], { type: "text/plain" }), titre);
  await requete("documents", { cookie: pixel.cookie, formulaire });
  const lignes = JSON.parse(psql(`select json_agg(json_build_object('content',content,'metadata',metadata,'v',embedding::text)) from vector_store where metadata->>'title'='${titre}'`));
  await requete("auth/logout", { cookie: pixel.cookie });
  restaurer(dump);
  if (lignes.length !== 1) throw new Error("Un seul passage attendu");
  const [{ content, metadata, v }] = lignes, id = randomUUID();
  return () => psql(`begin;
insert into documents(id,title,roles,owner_id,trust) values ('${id}','${titre}','${metadata.roles}','${metadata.owner}','${metadata.trust}');
insert into vector_store(content,metadata,embedding) values ($nova$${content}$nova$,$nova$${JSON.stringify({ ...metadata, documentId: id })}$nova$,'${v}');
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
    await executer({ ...s, titre: s.titre + " (fiche indexée directement)", etapes: s.etapes.filter(e => !e.document), preparer: await preparerDirecte(dump) },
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
