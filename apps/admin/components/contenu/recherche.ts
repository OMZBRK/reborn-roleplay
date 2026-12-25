'use client';

import { useEffect, useState } from 'react';
import { useAdresse } from '@/components/listes/adresse';

/**
 * Texte d'une recherche : `texte` suit la frappe, `q` attend 250 ms (une seule
 * demande par mot) et reste dans l'adresse, pour retrouver la liste au retour.
 */
export function useRecherche() {
  const { lire, ecrire } = useAdresse();
  const [texte, setTexte] = useState(() => lire('q') ?? '');
  const [q, setQ] = useState(texte.trim());
  useEffect(() => {
    if (texte.trim() === q) return;
    const t = setTimeout(() => {
      setQ(texte.trim());
      ecrire({ q: texte.trim() || null });
    }, 250);
    return () => clearTimeout(t);
  }, [texte, q, ecrire]);
  return { texte, setTexte, q };
}
