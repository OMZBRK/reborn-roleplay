'use client';

import { useCallback, useState } from 'react';

const PREFIXE = 'reborn-admin.brouillon:';

/**
 * Texte en cours de frappe, gardé dans l'onglet : changer de page ou recharger
 * ne le perd pas. Vide, il s'efface.
 */
export function useBrouillon(cle: string): [string, (texte: string) => void] {
  const [texte, setTexte] = useState(() => {
    try {
      return window.sessionStorage.getItem(PREFIXE + cle) ?? '';
    } catch {
      return '';
    }
  });
  const ecrire = useCallback(
    (t: string) => {
      setTexte(t);
      try {
        if (t) window.sessionStorage.setItem(PREFIXE + cle, t);
        else window.sessionStorage.removeItem(PREFIXE + cle);
      } catch {
        // Stockage indisponible : le brouillon vit le temps de la page.
      }
    },
    [cle],
  );
  return [texte, ecrire];
}

/** À la déconnexion : le poste peut servir à quelqu'un d'autre. */
export function oublierBrouillons() {
  try {
    for (const k of Object.keys(window.sessionStorage))
      if (k.startsWith(PREFIXE)) window.sessionStorage.removeItem(k);
  } catch {
    // Rien à oublier.
  }
}
