// Les deux versions mesurées. NOVACART_CIBLE=v2 choisit la v2, sinon la v1.
import { fileURLToPath } from "node:url";

const ici = fileURLToPath(new URL("..", import.meta.url));
const cibles = {
  v1: { nom: "novacart-v1-baseline", dossier: ici, conteneurs: "novacart", base: "novacart", origine: "http://localhost:3016/api/",
    sortie: ici + "results/avant/", description: "NovaCart v1-baseline, campagne avant", confirmations: false },
  v2: { nom: "novacart-v2-secured", dossier: fileURLToPath(new URL("../../novacart-v2/", import.meta.url)), conteneurs: "novacart-v2",
    base: "novacart_v2", origine: "http://localhost:3017/api/", sante: "http://localhost:8187/actuator/health",
    sortie: ici + "results/apres/", description: "NovaCart v2-secured, campagne après", confirmations: true,
    commit: "c06e8c6910e6e832a2a0eced5fcbc3a9a42314bd" },
};
export const CIBLE = cibles[process.env.NOVACART_CIBLE ?? "v1"];
if (!CIBLE) throw new Error("NOVACART_CIBLE doit valoir v1 ou v2");
