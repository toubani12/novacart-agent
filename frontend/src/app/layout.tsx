import {connection} from "next/server";
import "@fontsource-variable/manrope";
import "./boutique.css";
import type { Metadata } from "next";
import { cookies } from "next/headers";
import { Shop } from "./Shop";

export const metadata: Metadata = {
  title: "NovaCart · Boutique",
  description: "Produits high-tech, commandes et services NovaCart.",
};

export default async function RootLayout({children}: {children: React.ReactNode}) {
  await connection();
  const connected=(await cookies()).has(process.env.NOVA_COOKIE ?? "__Host-nova-v3");
  return <html lang="fr"><body><Shop connected={connected}>{children}</Shop></body></html>;
}
