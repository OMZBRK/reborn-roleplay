#!/usr/bin/env node
/**
 * Garde-fou du panel (PANEL_V2 §5.6), lancé par `pnpm build` avant
 * `next build` (pnpm ne lance pas les scripts `prebuild`), et à la main :
 * `pnpm garde-fou`. L'image Docker appelle `next build` directement : le
 * garde-fou ne bloque jamais un déploiement, il se lance en local.
 *
 * Refuse, dans le code des pages (app/, fichiers .ts et .tsx) :
 *  - les couleurs arbitraires `[var(--color-…)]` : le kit a ses classes
 *    (`text-fg-3`, `border-border`, `bg-surface-2`, `text-gold`…) ;
 *  - les couleurs `#hex` écrites en dur ;
 * et, dans app/ comme dans components/, les fenêtres natives
 * `window.confirm` / `window.prompt` (remplacées par useConfirm).
 *
 * Aucune page n'est en exception. Aucune dépendance : Node seul.
 */

import { readdirSync, readFileSync, statSync } from 'node:fs';
import { dirname, join, relative, sep } from 'node:path';
import { fileURLToPath } from 'node:url';

const RACINE = join(dirname(fileURLToPath(import.meta.url)), '..');

const REGLES = [
  {
    nom: 'couleur arbitraire [var(--color-…)] : utiliser une classe du kit',
    motif: /\[var\(--color[\w-]*\)\]/g,
    dossiers: ['app'],
  },
  {
    nom: 'couleur #hex écrite en dur : utiliser un token du kit',
    // #rgb, #rrggbb, #rrggbbaa après un guillemet, un espace, « : » ou « ( ».
    motif: /(?<=["'`\s:(])#(?:[0-9a-fA-F]{8}|[0-9a-fA-F]{6}|[0-9a-fA-F]{3})(?![\w-])/g,
    dossiers: ['app'],
  },
  {
    nom: 'fenêtre native du navigateur : utiliser useConfirm (components/ui/Dialog)',
    motif: /\bwindow\.(?:confirm|prompt)\s*\(/g,
    dossiers: ['app', 'components'],
  },
];

/** Fichiers .ts / .tsx d'un dossier, chemins relatifs à la racine du panel (séparateur « / »). */
function fichiers(dossier) {
  const out = [];
  const pile = [join(RACINE, dossier)];
  while (pile.length > 0) {
    const d = pile.pop();
    for (const nom of readdirSync(d)) {
      if (nom === 'node_modules' || nom.startsWith('.')) continue;
      const chemin = join(d, nom);
      if (statSync(chemin).isDirectory()) pile.push(chemin);
      else if (/\.(ts|tsx)$/.test(nom)) out.push(relative(RACINE, chemin).split(sep).join('/'));
    }
  }
  return out.sort();
}

const fautes = [];
for (const regle of REGLES) {
  for (const dossier of regle.dossiers) {
    for (const f of fichiers(dossier)) {
      const lignes = readFileSync(join(RACINE, f), 'utf8').split(/\r?\n/);
      lignes.forEach((ligne, i) => {
        for (const m of ligne.matchAll(regle.motif)) {
          fautes.push(`${f}:${i + 1}  ${m[0]}  → ${regle.nom}`);
        }
      });
    }
  }
}

if (fautes.length > 0) {
  console.error(`Garde-fou du panel : ${fautes.length} écart(s) au kit (PANEL_V2 §5.6)\n`);
  for (const f of fautes) console.error(`  ${f}`);
  process.exit(1);
}
console.log('Garde-fou du panel : aucun écart au kit.');
