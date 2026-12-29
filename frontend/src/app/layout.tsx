import {connection} from "next/server";
import "@fontsource-variable/manrope";
import "./style.css";
import type { Metadata } from "next";

export const metadata: Metadata = {
  title: "NovaCart Agent",
  description: "Votre assistant NovaCart pour le catalogue, les commandes et les ventes.",
};

export default async function RootLayout({children}: {children: React.ReactNode}) {
  await connection();
  return <html lang="fr"><body>{children}</body></html>;
}
