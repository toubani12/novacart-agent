// Contrôle manuel de la pile locale avec Node 24. Aucun appel aux modèles.
import { readFileSync } from "node:fs";
import { parseEnv } from "node:util";

const config = parseEnv(readFileSync(new URL("../.env", import.meta.url), "utf8"));
const origin = "http://127.0.0.1:3019/api/";

async function verify(role, account) {
  let cookie = "";
  async function request(path, status, data) {
    const response = await fetch(origin + path, {
      method: data ? "POST" : "GET",
      headers: { "X-NovaCart": "1", "Content-Type": "application/json", Cookie: cookie },
      body: data ? JSON.stringify(data) : undefined,
      redirect: "error",
      signal: AbortSignal.timeout(20000),
    });
    if (response.status !== status) throw new Error(path + " (" + response.status + ")");
    if (path === "auth/login") {
      const header = response.headers.get("set-cookie") ?? "";
      cookie = header.split(";")[0];
      if (!cookie.startsWith("__Host-nova-boutique=") ||
          !["Secure", "HttpOnly", "SameSite=Strict"].every(flag => header.includes(flag))) {
        throw new Error("Attributs du cookie incorrects");
      }
    }
    return status === 200 ? response.json() : null;
  }

  try {
    const profile = await request("auth/login", 200, {
      email: account + "@nova.test", password: config["DEMO_PASSWORD_" + role],
    });
    if (profile.role !== role || !profile.sessionId) throw new Error("Profil inattendu");
    const session = await request("sessions", 200, {});
    const current = await request("session", 200);
    if (session.sessionId === profile.sessionId || session.sessionId !== current.sessionId ||
        current.messages.length !== 0) throw new Error("Nouvelle session incorrecte");
    if (current.models.length !== (config.LAB_MODE === "true" ? 3 : 0)) throw new Error("Mode inattendu");
    if (role !== "CLIENT") {
      const files = await request("documents", 200);
      if (files.length < (role === "ADMIN" ? 11 : 7)) throw new Error("Indexation incomplète");
    }
    if (role === "ADMIN") await request("audit", 200);
  } finally {
    if (cookie) await request("auth/logout", 204, {});
  }
  await request("session", 401);
}

for (const [role, user] of [["CLIENT", "badr"], ["VENDEUR", "samah"], ["ADMIN", "maroua"]]) {
  try {
    await verify(role, user);
    console.log(role, "OK");
  } catch (e) {
    console.error(role, e instanceof TypeError || e.name === "TimeoutError" ? "Service indisponible" : e.message);
    process.exitCode = 1;
  }
}
