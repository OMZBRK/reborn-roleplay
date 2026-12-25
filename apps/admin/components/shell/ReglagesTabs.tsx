'use client';

import { useSearchParams } from 'next/navigation';
import { useDroits } from '@/lib/droits';
import { ONGLETS_REGLAGES, ongletsPermis } from '@/lib/navigation';
import { Tabs } from '@/components/ui/Tabs';

/** Onglet affiché : celui de l'adresse s'il est ouvert au grade, sinon Compte. */
export function useOngletReglages() {
  const { capacites } = useDroits();
  const permis = ongletsPermis(ONGLETS_REGLAGES, capacites);
  const demande = useSearchParams().get('onglet');
  return { permis, courant: permis.find((o) => o.cle === demande)?.cle ?? 'compte' };
}

/** Onglets de Réglages (paramètre `onglet` de l'adresse). */
export function ReglagesTabs() {
  const { permis, courant } = useOngletReglages();
  return (
    <Tabs
      label="Onglets des réglages"
      onglets={permis.map((o) => ({ ...o, actif: o.cle === courant }))}
    />
  );
}
