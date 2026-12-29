import type { NextConfig } from "next";

// L’environnement Azure express refuse les domaines personnalisés : Vercel reçoit celui de l’API et le transmet au backend.
const api = process.env.API_URL?.startsWith("https://") ? process.env.API_URL : undefined;
const config: NextConfig = {
  output: "standalone",
  poweredByHeader: false,
  rewrites: async () => ({
    beforeFiles: api ? [{
      source: "/:path*",
      has: [{ type: "host", value: "api-nova.phisitronics.tech" }],
      destination: api + "/:path*",
    }] : [],
    afterFiles: [],
    fallback: [],
  }),
};
export default config;
