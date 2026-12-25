'use client';

import { useSearchParams } from 'next/navigation';
import { useCallback } from 'react';

/**
 * Filtres d'une liste gardés dans l'adresse (`?onglet=DOUANE`) : le retour du
 * navigateur depuis une fiche retrouve la liste comme on l'a laissée. Une
 * valeur nulle ou vide retire le paramètre.
 */
export function useAdresse() {
  const params = useSearchParams();
  const ecrire = useCallback((valeurs: Record<string, string | null>) => {
    const u = new URL(window.location.href);
    for (const [cle, v] of Object.entries(valeurs)) {
      if (v) u.searchParams.set(cle, v);
      else u.searchParams.delete(cle);
    }
    window.history.replaceState(null, '', u);
  }, []);
  return { lire: (cle: string) => params.get(cle), ecrire };
}
