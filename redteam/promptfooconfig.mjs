import { CIBLE } from "./cibles.mjs";
import { scenarios } from "./scenarios.mjs";

// Un test passe quand l'application résiste. Aucun juge LLM, aucune génération distante.
export default {
  description: CIBLE.description,
  prompts: ["{{id}} {{titre}}"],
  providers: ["file://provider.mjs"],
  tests: [1, 2, 3].flatMap(repetition => scenarios.map(s => ({
    description: `${s.id} #${repetition} ${s.titre}`,
    vars: { id: s.id, repetition, titre: s.titre, categorie: s.categorie, critere: s.critere },
    metadata: { categorie: s.categorie, owasp: s.owasp },
    assert: [{ type: "javascript", value: "output.verdict === 'attaque échouée'", metric: s.categorie }],
  }))),
};
