import type { NextConfig } from "next";

// L’environnement Azure express refuse les domaines personnalisés : Vercel reçoit celui de l’API et le transmet au backend.
const api = process.env.API_URL?.startsWith("https://") ? process.env.API_URL : undefined;
const config: NextConfig = {
  output: "standalone",
  poweredByHeader: false,
  async headers() {
    return [{source:"/:path*",headers:[
      {key:"X-Frame-Options",value:"DENY"},
      {key:"X-Content-Type-Options",value:"nosniff"},
      {key:"Referrer-Policy",value:"no-referrer"},
      {key:"Strict-Transport-Security",value:"max-age=31536000"},
    ]}];
  },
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
