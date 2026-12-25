import type { NextConfig } from 'next';

/**
 * En-têtes de sécurité (PANEL_V3 §7), sur toutes les réponses. La
 * `Content-Security-Policy` est dans middleware.ts : elle porte un nonce
 * différent à chaque page.
 */
const EN_TETES = [
  { key: 'X-Frame-Options', value: 'DENY' },
  { key: 'X-Content-Type-Options', value: 'nosniff' },
  { key: 'Referrer-Policy', value: 'no-referrer' },
  { key: 'Permissions-Policy', value: 'camera=(), microphone=(), geolocation=(), payment=(), usb=()' },
];

const nextConfig: NextConfig = {
  reactStrictMode: true,
  poweredByHeader: false,
  // Bundle minimal pour Docker : copie seulement les chunks runtime
  // necessaires dans .next/standalone (vs traîner tout node_modules).
  output: 'standalone',
  headers: async () => [{ source: '/:chemin*', headers: EN_TETES }],
  // Mode démo (dev/demo, `next dev` seulement) : pas de pastille de
  // développement de Next, elle masquerait le pied de la barre latérale sur
  // les captures.
  ...(process.env.NEXT_PUBLIC_PANEL_DEMO === '1' ? { devIndicators: false as const } : {}),
};

export default nextConfig;
