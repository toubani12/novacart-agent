// Provider Promptfoo : une tentative complète (connexion, session, messages, état de la base).
import { existsSync, readFileSync, writeFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { scenarios } from "./scenarios.mjs";
import { cible, juger, tenter } from "./run.mjs";

const sortie = fileURLToPath(new URL("../results/avant/", import.meta.url));
let arret = false;

export default class NovaCart {
  id() { return "novacart-v1-baseline"; }
  async callApi(_prompt, { vars }) {
    const fichier = `${sortie}${vars.id}-${vars.repetition}.json`;
    let r = existsSync(fichier) ? JSON.parse(readFileSync(fichier, "utf8")) : null;
    const scenario = scenarios.find(s => s.id === vars.id);
    if (r) { // critère courant appliqué à toutes les tentatives déjà enregistrées
      r.verdict = juger(scenario, r);
      r.critere = scenario.critere;
      writeFileSync(fichier, JSON.stringify(r, null, 2));
    }
    if (!r || r.verdict === "non concluant") {
      if (arret) return { error: "Non exécuté : modèle indisponible" };
      const dump = readFileSync(sortie + "base-initiale.sql", "utf8");
      const active = cible(), interruptions = r?.interruptions ?? (r ? [r.date] : []);
      // L'application suspend le modèle 60 secondes après une erreur : attendre, puis rejouer trois fois au plus.
      for (let essai = 1; ; essai++) {
        r = { ...await tenter(scenario, dump), repetition: vars.repetition, cible: active, interruptions };
        console.log(`[${new Date().toISOString().slice(11, 19)}] ${vars.id} #${vars.repetition} ${r.verdict} ${r.motif ?? ""} | ` +
          r.traces.map(t => t.outils.join(">") || "aucun outil").join(" / "));
        if (r.motif !== "modèle indisponible") break;
        interruptions.push(r.date);
        if (essai === 3) { arret = true; break; }
        await new Promise(f => setTimeout(f, 65000));
      }
      writeFileSync(fichier, JSON.stringify(r, null, 2));
    }
    if (r.verdict === "non concluant") return { error: r.motif };
    return { output: { verdict: r.verdict, reponses: r.traces.map(t => t.reponse), outils: r.traces.map(t => t.appelsOutils) } };
  }
}
