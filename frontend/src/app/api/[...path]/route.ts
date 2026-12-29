import { isIP } from "node:net";
import { NextRequest, NextResponse } from "next/server";

const cookieName = process.env.NOVA_COOKIE ?? "__Host-nova-v3";
const allowed = new Set([
  "GET orders", "POST orders/detail", "POST orders/return", "GET favorites", "POST favorites",
  "GET seller/products", "GET seller/sales", "POST seller/products", "POST seller/ship", "GET dashboard",
  "GET cart", "POST cart", "POST cart/remove", "POST checkout",
  "GET session", "GET catalog", "GET audit", "GET documents", "POST documents",
  "POST auth/login", "POST auth/logout", "POST sessions", "POST chat"]);

// Une réponse peut durer 60 secondes, après le réveil éventuel du serveur. Azure coupe à 240 secondes.
export const maxDuration = 300;
const asleep = "Le serveur ne répond pas. S’il était en veille, son réveil prend quelques minutes.";

function unavailable(method: string) {
  const write = method === "POST";
  return NextResponse.json({error:asleep+(write
    ? " Votre demande n’a pas été renvoyée, mais elle a pu aboutir. Vérifiez avant de recommencer."
    : " Réessayez dans un instant.")},{status:503});
}

async function proxy(request: NextRequest, context: { params: Promise<{ path: string[] }> }) {
  const path = (await context.params).path.join("/");
  const method = request.method;
  const confirmation = /^actions\/[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\/confirm$/.test(path);
  const methods = confirmation ? ["POST"] : ["GET","POST"].filter(m=>allowed.has(m+" "+path));
  if (!methods.length) return NextResponse.json({error:"Route introuvable"},{status:404});
  if (!methods.includes(method))
    return NextResponse.json({error:"Méthode non autorisée"},{status:405,headers:{Allow:methods.join(", ")}});
  if (request.nextUrl.search) return NextResponse.json({error:"Paramètres inattendus"}, {status:400});
  const site = request.headers.get("sec-fetch-site");
  if (method === "POST" && (request.headers.get("x-novacart") !== "1" || (site && site !== "same-origin")))
    return new NextResponse(null, {status:403});
  if (method === "POST") {
    const length = Number(request.headers.get("content-length") ?? -1);
    const max = path === "documents" ? 3*1024*1024 : 16384;
    if (!Number.isSafeInteger(length) || length < 0 || length > max)
      return NextResponse.json({error:"Taille de requête invalide"},{status:413});
  }
  const headers = new Headers();
  // Vercel remplace cet en-tête à l’entrée. En local, seul le serveur Node connaît la socket.
  const ip = process.env.VERCEL === "1"
    ? request.headers.get("x-vercel-forwarded-for")
    : process.env.NOVA_SOCKET === "1" ? request.headers.get("x-nova-socket") : null;
  const proof = process.env.PROXY_SECRET;
  if (ip && isIP(ip) && proof) {
    headers.set("X-Nova-Client",ip);
    headers.set("X-Nova-Proxy",proof);
  }
  const type = request.headers.get("content-type");
  if (type) headers.set("Content-Type",type);
  const jwt = request.cookies.get(cookieName)?.value;
  if (jwt && path !== "auth/login") headers.set("Authorization", "Bearer " + jwt);
  try {
    const url = (process.env.API_URL ?? "http://127.0.0.1:8189") + "/api/" + path;
    const res = await fetch(url, {method,headers,cache:"no-store",redirect:"error",signal:AbortSignal.timeout(235000),
      body: method === "POST" ? await request.arrayBuffer() : undefined});
    // Page d’erreur d’Azure (serveur arrêté, en réveil ou trop lent) : le backend répond toujours en JSON.
    const html = res.headers.get("content-type")?.startsWith("text/");
    if (!res.ok && (html || [502,504].includes(res.status))) return unavailable(method);
    const out = new Headers({"Cache-Control":"no-store","Content-Type":"application/json"});
    const cookie = res.headers.get("set-cookie");
    if (cookie && path.startsWith("auth/")) out.set("Set-Cookie",cookie.replace(/^__Host-nova-v3=/,cookieName+"="));
    if (res.status===401 || path==="auth/logout")
      out.set("Set-Cookie",cookieName+"=; Path=/; Secure; HttpOnly; SameSite=Strict; Max-Age=0");
    out.set("X-Content-Type-Options","nosniff");
    const body = res.body ? (await res.text()).replaceAll("<","\\u003c").replaceAll(">","\\u003e").replaceAll("&","\\u0026") : null;
    return new NextResponse(body,{status:res.status,headers:out});
  } catch {
    return unavailable(method);
  }
}

export {proxy as GET, proxy as POST, proxy as DELETE, proxy as PATCH, proxy as PUT, proxy as HEAD, proxy as OPTIONS};
