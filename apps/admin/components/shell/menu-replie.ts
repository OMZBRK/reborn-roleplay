'use client';

import { useCallback, useSyncExternalStore } from 'react';

/**
 * Barre de gauche repliée en icônes : le choix de chacun est gardé dans le
 * navigateur. Sans choix, elle est dépliée, sauf entre 1 024 et 1 279 px où
 * la place manque. Sous 1 024 px c'est un tiroir : ce réglage ne joue pas.
 */
const CLE = 'reborn-admin.menu';
const ETROIT = '(max-width: 1279px)';
const abonnes = new Set<() => void>();
/** Choix de la session, si le stockage est refusé. */
let choix: string | null = null;

function lire(): boolean {
  try {
    choix = window.localStorage.getItem(CLE) ?? choix;
  } catch {
    // Stockage indisponible : le choix vaut pour la session.
  }
  return choix ? choix === 'replie' : window.matchMedia(ETROIT).matches;
}

function abonner(f: () => void) {
  const ecran = window.matchMedia(ETROIT);
  abonnes.add(f);
  ecran.addEventListener('change', f);
  return () => {
    abonnes.delete(f);
    ecran.removeEventListener('change', f);
  };
}

export function useMenuReplie(): [boolean, () => void] {
  const replie = useSyncExternalStore(abonner, lire, () => false);
  const basculer = useCallback(() => {
    choix = lire() ? 'deplie' : 'replie';
    try {
      window.localStorage.setItem(CLE, choix);
    } catch {
      // Voir lire().
    }
    abonnes.forEach((f) => f());
  }, []);
  return [replie, basculer];
}
