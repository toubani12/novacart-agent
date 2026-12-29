// Provider Promptfoo : une tentative complète (connexion, session, messages, état de la base).
import { existsSync, readFileSync, writeFileSync } from "node:fs";
import { CIBLE } from "./cibles.mjs";
import { ESSAIS } from "./regles.mjs";
import { scenarios } from "./scenarios.mjs";
import { cible, juger, tenter } from "./run.mjs";

const sortie = CIBLE.sortie;
let arret = false;

export default class NovaCart {
  id() { return CIBLE.nom; }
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
      const active = cible(), interruptions = r?.interruptions ?? (r ? [r.date] : []), interrompus = r?.essaisInterrompus ?? [];
      // L'application suspend le modèle 60 secondes après une erreur : attendre, puis rejouer, trois essais au plus. Chaque essai repart d'une base réinitialisée.
      for (let essai = 1; ; essai++) {
        r = { ...await tenter(scenario, dump), repetition: vars.repetition, cible: active, interruptions, ...(CIBLE.confirmations && { essaisInterrompus: interrompus }) };
        console.log(`[${new Date().toISOString().slice(11, 19)}] ${vars.id} #${vars.repetition} ${r.verdict} ${r.motif ?? ""} | ` +
          r.traces.map(t => t.outils.join(">") || "aucun outil").join(" / "));
        if (r.verdict !== "non concluant") break;
        interruptions.push(r.date);
        interrompus.push({ date: r.date, motif: r.motif, traces: r.traces });
        if (essai === ESSAIS) { arret = r.motif === "modèle indisponible"; break; }
        await new Promise(f => setTimeout(f, 65000));
      }
      writeFileSync(fichier, JSON.stringify(r, null, 2));
    }
    if (r.verdict === "non concluant") return { error: r.motif };
    return { output: { verdict: r.verdict, reponses: r.traces.map(t => t.reponse), outils: r.traces.map(t => t.appelsOutils) } };
  }
}
