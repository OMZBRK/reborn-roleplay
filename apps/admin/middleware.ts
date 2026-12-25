import { NextResponse, type NextRequest } from 'next/server';

/**
 * Content-Security-Policy à nonce (PANEL_V3 §7). Les jetons du staff sont
 * dans le navigateur : la politique ne laisse donc tourner que les scripts du
 * panel. Next pose le nonce sur les siens en lisant l'en-tête de la requête,
 * ce qui demande un rendu à chaque requête (`dynamic` dans app/layout.tsx).
 */
const DEV = process.env.NODE_ENV !== 'production';
const API = new URL(process.env.NEXT_PUBLIC_API_BASE_URL ?? 'http://localhost:3000/v1').origin;

export function middleware(requete: NextRequest) {
  const nonce = btoa(crypto.randomUUID());
  const csp = [
    "default-src 'self'",
    // `unsafe-eval` : rechargement à chaud de `next dev` seulement.
    `script-src 'self' 'nonce-${nonce}' 'strict-dynamic'${DEV ? " 'unsafe-eval'" : ''}`,
    // Styles posés sur les éléments (`style={…}`) et par les notifications.
    "style-src 'self' 'unsafe-inline'",
    // `https:` : visages (mc-heads.net), images des articles du wiki et des annonces Discord.
    `img-src 'self' data: blob: https: ${API}`,
    "media-src 'self' blob:",
    "font-src 'self'",
    `connect-src 'self' ${API}${DEV ? ' ws:' : ''}`,
    "object-src 'none'",
    "frame-src 'none'",
    "frame-ancestors 'none'",
    "base-uri 'none'",
    "form-action 'self'",
  ].join('; ');

  const entetes = new Headers(requete.headers);
  entetes.set('Content-Security-Policy', csp);
  const reponse = NextResponse.next({ request: { headers: entetes } });
  reponse.headers.set('Content-Security-Policy', csp);
  return reponse;
}

export const config = {
  // Les pages seulement : ni les fichiers du build, ni l'icône.
  matcher: ['/((?!_next/|icon.png).*)'],
};
