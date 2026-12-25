'use client';

import { useEffect, useRef, useState } from 'react';
import { ApiError, api } from '@/lib/api';
import { LIGNES_GARDEES, preparer, type Ligne } from './lignes';
import type { LigneBrute, Presence, ReponseLignes } from './types';

const RYTHME_MS = 1_000;
/** Serveur hors ligne : inutile d'insister, il se signale lui-même. */
const RYTHME_HORS_LIGNE_MS = 3_000;
const REPRISES_MS = [2_000, 4_000, 8_000, 10_000];

export interface Flux {
  lignes: readonly Ligne[];
  /** null : première réponse attendue. */
  presence: Presence | null;
  /** Dernier échec, effacé à la première réponse. */
  erreur: unknown;
}

/**
 * Lignes d'un serveur, demandées chaque seconde tant que l'onglet est visible
 * (l'API en déduit que quelqu'un regarde). Un serveur redémarré change de
 * `session` : l'affichage repart de zéro. Une API redémarrée ne connaît plus
 * de session : on garde ce qu'on a, la suite reprend au bon numéro.
 */
export function useFlux(serveur: string): Flux & { reessayer: () => void } {
  const [flux, setFlux] = useState<Flux>({ lignes: [], presence: null, erreur: null });
  const relancer = useRef<() => void>(() => {});

  useEffect(() => {
    let vivant = true;
    let enVol = false;
    let minuteur = 0;
    let echecs = 0;
    let session: string | null = null;
    let derniere: LigneBrute | null = null;
    let repere: string | null = null;

    function recevoir(r: ReponseLignes) {
      const redemarre = r.session !== null && session !== null && r.session !== session;
      if (redemarre) {
        derniere = null;
        repere = 'Le serveur a redémarré';
      }
      session = r.session ?? session;
      const nouvelles = preparer(r.lignes, derniere, repere);
      if (nouvelles.length > 0) {
        derniere = r.lignes[r.lignes.length - 1]!;
        repere = null;
      }
      const { enLigne, derniereNouvelle, etat } = r;
      setFlux((f) => ({
        lignes: redemarre
          ? nouvelles
          : nouvelles.length > 0
            ? [...f.lignes, ...nouvelles].slice(-LIGNES_GARDEES)
            : f.lignes,
        presence: { enLigne, derniereNouvelle, etat },
        erreur: null,
      }));
    }

    async function tour() {
      window.clearTimeout(minuteur);
      if (!vivant || enVol || document.hidden) return;
      enVol = true;
      let suivant = RYTHME_MS;
      try {
        const qs = new URLSearchParams();
        if (session && derniere) {
          qs.set('session', session);
          qs.set('apres', String(derniere.n));
        }
        const r = await api<ReponseLignes>(`/admin/console/${encodeURIComponent(serveur)}/lignes?${qs}`);
        if (!vivant) return;
        echecs = 0;
        recevoir(r);
        if (!r.enLigne) suivant = RYTHME_HORS_LIGNE_MS;
      } catch (e) {
        if (!vivant) return;
        setFlux((f) => ({ ...f, erreur: e }));
        // Session expirée ou serveur retiré du grade : insister n'y changera rien.
        if (e instanceof ApiError && [401, 403, 404].includes(e.status)) return;
        suivant = REPRISES_MS[Math.min(echecs++, REPRISES_MS.length - 1)]!;
      } finally {
        enVol = false;
      }
      minuteur = window.setTimeout(tour, suivant);
    }

    relancer.current = () => void tour();
    const surVisibilite = () => void tour();
    document.addEventListener('visibilitychange', surVisibilite);
    void tour();
    return () => {
      vivant = false;
      window.clearTimeout(minuteur);
      document.removeEventListener('visibilitychange', surVisibilite);
    };
  }, [serveur]);

  return { ...flux, reessayer: () => relancer.current() };
}
