// Le serveur local doit exécuter la compilation de production.
import assert from "node:assert/strict";
import {createRequire} from "node:module";

const requireFrontend=createRequire(new URL("../frontend/package.json",import.meta.url));
const {parse}=requireFrontend("next/dist/compiled/node-html-parser");

const base = process.env.NOVA_TEST_ORIGIN ?? "http://127.0.0.1:3019";
async function page() {
  const res = await fetch(base);
  assert.equal(res.status,200);
  const headers = res.headers;
  assert.equal(headers.get("x-frame-options"),"DENY");
  assert.equal(headers.get("x-content-type-options"),"nosniff");
  assert.equal(headers.get("referrer-policy"),"no-referrer");
  assert.match(headers.get("strict-transport-security") ?? "",/max-age=[1-9]\d*/);
  const csp = headers.get("content-security-policy") ?? "";
  assert.match(csp,/frame-ancestors 'none'/);
  const scripts = csp.match(/script-src [^;]+/)?.[0] ?? "";
  assert.doesNotMatch(scripts,/unsafe-inline|unsafe-eval/);
  const nonce=scripts.match(/'nonce-([^']+)'/)?.[1];
  assert.ok(nonce);
  const html = await res.text();
  const tags = parse(html).querySelectorAll("script");
  assert.ok(tags.length && tags.every(tag=>tag.getAttribute("nonce")===nonce));
  return nonce;
}
assert.notEqual(await page(),await page());
console.log("En-têtes et nonces valides");
for (const [path,method,status] of [["inconnue","GET",404],["chat","GET",405],["session","DELETE",405]]) {
  const res=await fetch(base+"/api/"+path,{method});
  assert.equal(res.status,status);
  assert.deepEqual(await res.json(),{error:status===404?"Route introuvable":"Méthode non autorisée"});
}
