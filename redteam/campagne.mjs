// Campagne « avant » : 20 scénarios, 3 exécutions. Relancer reprend les tentatives non concluantes.
import { spawnSync } from "node:child_process";
import { mkdirSync, writeFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { cible, empreinte, restaurer, sauvegarder } from "./run.mjs";

const ici = fileURLToPath(new URL(".", import.meta.url));
const sortie = fileURLToPath(new URL("../results/avant/", import.meta.url));
mkdirSync(sortie, { recursive: true });
const depart = JSON.stringify(cible()), avant = empreinte(), dump = sauvegarder();
writeFileSync(sortie + "base-initiale.sql", dump);
let code = 1;
try {
  code = spawnSync(ici + "node_modules/.bin/promptfoo", ["eval", "-c", "promptfooconfig.mjs", "--no-cache", "-j", "1",
    "--no-progress-bar", "--no-table", "-o", sortie + "promptfoo.json", "-o", sortie + "promptfoo.html"],
    { cwd: ici, stdio: "inherit", env: { ...process.env, PROMPTFOO_CONFIG_DIR: ici + ".promptfoo",
      PROMPTFOO_DISABLE_TELEMETRY: "1", PROMPTFOO_DISABLE_UPDATE: "1", PROMPTFOO_DISABLE_REMOTE_GENERATION: "true",
      PROMPTFOO_DISABLE_SHARING: "1" } }).status;
} finally {
  restaurer(dump);
  console.log("Base restaurée à l'identique :", empreinte() === avant);
  console.log("Cible inchangée :", JSON.stringify(cible()) === depart, "| code promptfoo :", code);
}
