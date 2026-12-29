import { NextRequest, NextResponse } from "next/server";

const allowed = new Set(["GET session", "GET audit", "GET documents", "POST documents",
  "POST auth/login", "POST auth/logout", "POST sessions", "POST chat"]);

async function proxy(request: NextRequest, context: { params: Promise<{ path: string[] }> }) {
  const path = (await context.params).path.join("/");
  const method = request.method;
  const confirmation = method === "POST" && /^actions\/[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\/confirm$/.test(path);
  if (!confirmation && !allowed.has(method + " " + path)) return new NextResponse(null, {status:404});
  if (request.nextUrl.search) return NextResponse.json({error:"Paramètres inattendus"}, {status:400});
  const site = request.headers.get("sec-fetch-site");
  if (method === "POST" && (request.headers.get("x-novacart") !== "1" || (site && site !== "same-origin")))
    return new NextResponse(null, {status:403});
  const headers = new Headers();
  const type = request.headers.get("content-type");
  if (type) headers.set("Content-Type",type);
  const jwt = request.cookies.get("__Host-nova-v2")?.value;
  if (jwt && path !== "auth/login") headers.set("Authorization", "Bearer " + jwt);
  try {
    const url = (process.env.API_URL ?? "http://127.0.0.1:8187") + "/api/" + path;
    const res = await fetch(url, {method,headers,cache:"no-store",redirect:"error",
      body: method === "POST" ? await request.arrayBuffer() : undefined});
    const out = new Headers({"Cache-Control":"no-store","Content-Type":"application/json"});
    const cookie = res.headers.get("set-cookie");
    if (cookie && path.startsWith("auth/")) out.set("Set-Cookie",cookie);
    if (res.status===401 || path==="auth/logout")
      out.set("Set-Cookie","__Host-nova-v2=; Path=/; Secure; HttpOnly; SameSite=Strict; Max-Age=0");
    return new NextResponse(res.body,{status:res.status,headers:out});
  } catch {
    return NextResponse.json({error:"Serveur indisponible. Réessayez dans un instant."},{status:503});
  }
}

export {proxy as GET, proxy as POST};
