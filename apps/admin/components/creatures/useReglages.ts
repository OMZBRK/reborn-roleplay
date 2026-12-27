'use client';

import { useCallback, useEffect, useRef, useState } from 'react';
import { changements, fusionner, ordresDe, saisieDe, type Saisie } from './reglages';
import type { ActionOrdre, Regles } from './types';
import type { Issue } from '@/components/pont/usePont';

/** Le serveur renvoie ses réglages à l'échange suivant ; au-delà, quelque chose bloque. */
const ATTENTE_REGLAGES_MS = 15_000;

const pause = (ms: number) => new Promise((r) => window.setTimeout(r, ms));

/**
 * Réglages en cours de saisie. La saisie part d'une version précise ; si
 * quelqu'un enregistre entre-temps, elle est mise de côté, la page montre les
 * réglages neufs, et on peut la reprendre par-dessus. « Enregistrer » envoie
 * un ordre par partie changée, chacun sur la version laissée par le précédent.
 */
export function useReglages(
  regles: Regles | null,
  nomGroupe: (id: string) => string,
  envoyer: (action: ActionOrdre, donnees: object) => Promise<Issue>,
) {
  /** Réglages du serveur sur lesquels la saisie repose. */
  const [base, setBase] = useState<Regles | null>(null);
  const [saisie, setSaisie] = useState<Saisie | null>(null);
  /** Saisie d'avant le changement d'un autre, et les réglages dont elle partait. */
  const [aCote, setACote] = useState<{ avant: Saisie; mienne: Saisie } | null>(null);
  const [etape, setEtape] = useState<{ n: number; total: number } | null>(null);
  const [echec, setEchec] = useState<Issue | null>(null);
  const recus = useRef(regles);
  recus.current = regles;
  const vivant = useRef(true);
  useEffect(() => {
    vivant.current = true;
    return () => void (vivant.current = false);
  }, []);

  useEffect(() => {
    // Pendant un enregistrement, c'est lui qui suit les versions.
    if (!regles || etape || regles === base) return;
    if (base && saisie && regles.version !== base.version) {
      const [avant, neufs] = [saisieDe(base), saisieDe(regles)];
      // Tout ce qui a changé est déjà dans la saisie : c'est notre enregistrement, dont une réponse s'était perdue.
      const laNotre = ordresDe(fusionner(avant, neufs, saisie), saisie).length === 0;
      if (!laNotre && ordresDe(avant, saisie).length > 0) {
        // Le dernier geste gagne : la saisie du moment passe par-dessus celle qui attendait déjà.
        setACote((c) => ({ avant, mienne: c ? fusionner(avant, saisie, fusionner(c.avant, c.mienne, avant)) : saisie }));
      }
      // Reste à envoyer : la saisie continue, sur les réglages neufs.
      if (!laNotre || ordresDe(neufs, saisie).length === 0) {
        setSaisie(null);
        setEchec(null);
      }
    }
    setBase(regles);
  }, [regles, base, saisie, etape]);

  const depart = base ?? regles;
  const enPlace = depart && saisieDe(depart);
  const affichee = saisie ?? enPlace;
  const modifs = enPlace && saisie ? changements(enPlace, saisie, nomGroupe) : [];

  const changer = useCallback(
    (f: (s: Saisie) => Saisie) => {
      setEchec(null);
      setSaisie((s) => {
        const courante = s ?? (recus.current && saisieDe(recus.current));
        return courante && f(courante);
      });
    },
    [],
  );

  /** Vrai si tout est enregistré. */
  async function enregistrer(): Promise<boolean> {
    if (!base || !saisie || etape) return false;
    const ordres = ordresDe(saisieDe(base), saisie);
    let courants = base;
    setEchec(null);
    try {
      for (const [i, { action, donnees }] of ordres.entries()) {
        setEtape({ n: i + 1, total: ordres.length });
        const issue = await envoyer(action, { versionBase: courants.version, ...donnees });
        if (!issue.ok) {
          setEchec(issue);
          return false;
        }
        const limite = Date.now() + ATTENTE_REGLAGES_MS;
        // Rien du tout : l'API vient de redémarrer et redemande les réglages au serveur.
        const pasEncore = () => !recus.current || recus.current.version === courants.version;
        while (vivant.current && pasEncore() && Date.now() < limite) await pause(150);
        if (!vivant.current) return false;
        const suivants = recus.current;
        // Le nôtre fait +1. Autre chose : quelqu'un a enregistré juste après, ou rien n'est revenu.
        if (suivants?.version !== courants.version + 1) {
          if (pasEncore()) {
            setEchec({ ok: false, ton: 'attention', texte: 'Enregistré, mais la page n’a pas reçu la suite. Recharge-la.' });
          }
          return false;
        }
        courants = suivants;
        setBase(courants);
      }
      setSaisie(null);
      return true;
    } finally {
      setEtape(null);
    }
  }

  return {
    /** Ce que la page montre : la saisie, ou les réglages en place. */
    affichee,
    enPlace,
    modifs,
    /** Changements d'une saisie mise de côté par ceux d'un autre. */
    misDeCote: aCote ? changements(aCote.avant, aCote.mienne, nomGroupe) : null,
    etape,
    echec,
    changer,
    abandonner: () => {
      setSaisie(null);
      setEchec(null);
    },
    enregistrer,
    reprendre: () => {
      if (aCote && enPlace && affichee) {
        setSaisie(fusionner(enPlace, affichee, fusionner(aCote.avant, aCote.mienne, enPlace)));
      }
      setACote(null);
    },
    oublier: () => setACote(null),
  };
}

export type Reglages = ReturnType<typeof useReglages>;
