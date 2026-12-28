import fs from 'node:fs';
import path from 'node:path';

const root = process.env.RESULTS;
const files = fs.readdirSync(root, {recursive:true}).filter(f=>f.endsWith('.sarif'));
if (!files.length) throw new Error("Analyse SARIF absente");
for (const file of files) {
  const report = JSON.parse(fs.readFileSync(path.join(root,file),'utf8'));
  for (const {tool,results} of report.runs) {
    const rules = [tool.driver,...(tool.extensions ?? [])].flatMap(t=>t.rules??[]);
    for (const result of results) {
      const matching = rules.filter(r=>r.id===result.ruleId);
      const scores = matching.map(rule=>Number(rule.properties?.['security-severity'] ?? 0));
      if (Math.max(...scores, Number(result.properties?.['security-severity'] ?? 0))>=7) {
        console.error("Alerte de sécurité",result.ruleId);
        process.exitCode=1;
      }
    }
  }
}
