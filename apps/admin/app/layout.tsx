import type { Metadata } from 'next';
import localFont from 'next/font/local';
import { QueryProvider } from './providers';
import './globals.css';

/**
 * Inter Variable pour tout le texte (PANEL_V3 §4), copiée du launcher.
 * next/font l'embarque dans le build (.next/static) : rien ne part vers un
 * serveur de polices.
 */
const inter = localFont({
  src: './fonts/inter-variable.woff2',
  variable: '--font-inter',
  weight: '100 900',
  display: 'swap',
});

export const metadata: Metadata = {
  title: 'Panel staff · Reborn',
  description: 'Outils du staff de Reborn : candidatures, tickets, joueurs, contenu.',
  // Outil interne : jamais dans un moteur de recherche.
  robots: { index: false, follow: false },
};

/** Rendu à chaque requête : le nonce de la politique de sécurité change (middleware.ts). */
export const dynamic = 'force-dynamic';

export default function RootLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return (
    <html lang="fr" className={inter.variable}>
      <body>
        <QueryProvider>{children}</QueryProvider>
      </body>
    </html>
  );
}
