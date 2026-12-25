'use client';

import { useSearchParams } from 'next/navigation';
import { useCallback } from 'react';
import { gardeArmee } from './garde-sortie';

/**
 * Ce qui est ouvert dans une page (dossier, technique, article), gardé dans
 * l'adresse : « Précédent » revient à la liste, et le lien se partage. Les
 * filtres, eux, passent par components/listes/adresse.ts.
 */
export function useVue() {
  const params = useSearchParams();
  const aller = useCallback((valeurs: Record<string, string | null>) => {
    const u = new URL(window.location.href);
    for (const [cle, v] of Object.entries(valeurs)) {
      if (v) u.searchParams.set(cle, v);
      else u.searchParams.delete(cle);
    }
    if (u.href === window.location.href) return;
    // Après un travail abandonné, la vue suivante prend la place de l'étape de la garde.
    window.history[gardeArmee() ? 'replaceState' : 'pushState'](null, '', u);
  }, []);
  return { lire: (cle: string) => params.get(cle), aller };
}
