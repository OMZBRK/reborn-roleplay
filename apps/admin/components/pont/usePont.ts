'use client';

import { useQueryClient } from '@tanstack/react-query';
import { useCallback, useEffect, useRef, useState } from 'react';
import { codeRefus, enCours } from '@/components/console/types';
import { messageErreur } from '@/components/ui/States';
import { ApiError, api } from '@/lib/api';
import type { OrdreEnvoye, ReponsePont } from './types';

/** Clé React Query d'un module : la liste des serveurs, puis le reste derrière. */
export const cleModule = (module: string) => ['admin', module] as const;

const RYTHME_MS = 1_000;
/** Serveur hors ligne : inutile d'insister. */
const RYTHME_HORS_LIGNE_MS = 3_000;
const PRESSE_MS = 6_000;
const REPRISES_MS = [2_000, 4_000, 8_000, 10_000];
/** Un réseau perdu sans coupure nette laisserait la requête, et la page, en suspens. */
const LECTURE_MAX_MS = 8_000;
const ENVOI_MAX_MS = 15_000;
/** 30 s de vie, plus 15 s pour l'issue : au-delà, elle ne viendra plus. */
const SANS_REPONSE_MS = 45_000;

/** Ce qu'un ordre a donné, en une phrase à montrer telle quelle. */
export interface Issue {
  ok: boolean;
  ton: 'succes' | 'attention' | 'danger';
  texte: string;
}

/** Suivi d'un geste, affiché là où il a été fait. */
export type Suivi = Issue | { ton: 'cours'; texte: string };

export interface Flux<R> {
  /** null : première réponse attendue. */
  reponse: R | null;
  /** Deuxième échec de suite, délai dépassé ou refus ; effacé à la première réponse. Un raté isolé ne ferme rien. */
  erreur: unknown;
}

const chemin = (module: string, serveur: string) => `/admin/${module}/${encodeURIComponent(serveur)}`;

/** Le détail n'est renvoyé que s'il change : on garde celui que l'on a. */
export function garderDetail<R extends ReponsePont & { detail: unknown }>(avant: R | null, r: R): R {
  // Sans empreinte, l'API ne connaît plus ce serveur : elle vient de redémarrer. Le détail suivra.
  return r.detail || r.empreinte === null || !avant ? r : { ...r, detail: avant.detail };
}

/** Ce qui n'a pas changé garde sa référence : la page ne redessine que le reste. */
function stable<R extends object>(avant: R | null, r: R): R {
  if (!avant) return r;
  const suite = { ...r };
  for (const c in suite) {
    if (suite[c] !== avant[c] && JSON.stringify(suite[c]) === JSON.stringify(avant[c])) suite[c] = avant[c];
  }
  return suite;
}

function issueDe(o: OrdreEnvoye): Issue {
  switch (o.etat) {
    case 'faite':
      return { ok: true, ton: 'succes', texte: o.detail ?? 'Fait.' };
    case 'expiree':
      return { ok: false, ton: 'attention', texte: 'Le serveur n’a pas répondu à temps : rien n’a changé.' };
    case 'sans_reponse':
      return { ok: false, ton: 'attention', texte: SANS_REPONSE };
    case 'erreur':
      return { ok: false, ton: 'danger', texte: o.detail ?? 'Le serveur a rencontré une erreur.' };
    default:
      return { ok: false, ton: 'attention', texte: o.detail ?? 'Refusé par le serveur.' };
  }
}
const SANS_REPONSE = 'Sans réponse du serveur : vérifie ce qui a changé avant de recommencer.';

/**
 * État d'un module du pont sur un serveur, demandé chaque seconde tant que
 * l'onglet est visible (l'API en déduit que quelqu'un regarde), et envoi des
 * ordres. Un ordre est suivi dans les réponses suivantes jusqu'à la phrase du
 * serveur. `garder` complète une réponse avec ce que l'API n'a pas répété.
 */
export function usePont<R extends ReponsePont>(
  module: string,
  serveur: string,
  garder: (avant: R | null, r: R) => R,
  /** Moins souvent, pour ce qui change peu ; chaque seconde dès qu'un ordre est parti. */
  rythmeMs = RYTHME_MS,
) {
  const qc = useQueryClient();
  const [flux, setFlux] = useState<Flux<R>>({ reponse: null, erreur: null });
  /** Par endroit de la page d'où part un ordre. */
  const [suivis, setSuivis] = useState<Partial<Record<string, Suivi>>>({});
  const relancer = useRef<() => void>(() => {});
  /** Ordres partis, en attente de leur issue. */
  const attendus = useRef(new Map<string, { depuis: number; finir: (i: Issue) => void }>());

  useEffect(() => {
    let vivant = true;
    let enVol = false;
    let minuteur = 0;
    let echecs = 0;
    let connue: R | null = null;
    /** Un ordre vient d'aboutir : son effet se lit dans les secondes qui suivent. */
    let presse = 0;

    function solder(ordres: readonly OrdreEnvoye[]) {
      for (const [id, { depuis, finir }] of attendus.current) {
        const o = ordres.find((x) => x.id === id);
        const fini = o && !enCours(o.etat);
        if (!fini && Date.now() - depuis < SANS_REPONSE_MS) continue;
        attendus.current.delete(id);
        presse = Date.now() + PRESSE_MS;
        finir(fini ? issueDe(o) : { ok: false, ton: 'attention', texte: SANS_REPONSE });
      }
    }

    async function tour() {
      window.clearTimeout(minuteur);
      if (!vivant || enVol || document.hidden) return;
      enVol = true;
      let suivant = RYTHME_MS;
      try {
        const qs = connue?.empreinte ? `?${new URLSearchParams({ empreinte: connue.empreinte })}` : '';
        const r = await api<R>(chemin(module, serveur) + qs, { signal: AbortSignal.timeout(LECTURE_MAX_MS) });
        if (!vivant) return;
        echecs = 0;
        connue = stable(connue, garder(connue, r));
        setFlux({ reponse: connue, erreur: null });
        solder(r.ordres);
        if (!r.enLigne) suivant = RYTHME_HORS_LIGNE_MS;
        // Rien n'attend : ni un ordre, ni ce qu'il vient de changer, ni un premier état.
        else if (attendus.current.size === 0 && Date.now() > presse && r.etatA !== null) suivant = rythmeMs;
      } catch (e) {
        if (!vivant) return;
        // Session expirée, grade changé ou serveur retiré : insister n'y changera rien.
        const refus = e instanceof ApiError && [401, 403, 404].includes(e.status);
        if (refus || echecs > 0 || e instanceof DOMException) setFlux((f) => ({ ...f, erreur: e }));
        solder([]);
        if (refus) return;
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
  }, [module, serveur, garder, rythmeMs]);

  /** Envoie un ordre et attend la phrase du serveur. Ne lève jamais. */
  const envoyer = useCallback(
    async (action: string, donnees: object = {}): Promise<Issue> => {
      try {
        const { id } = await api<{ id: string }>(`${chemin(module, serveur)}/${action}`, {
          method: 'POST',
          body: donnees,
          signal: AbortSignal.timeout(ENVOI_MAX_MS),
        });
        void qc.invalidateQueries({ queryKey: [...cleModule(module), serveur, 'ordres'] });
        const issue = new Promise<Issue>((finir) => attendus.current.set(id, { depuis: Date.now(), finir }));
        relancer.current();
        return await issue;
      } catch (e) {
        // Double authentification échue, plugin retiré : la liste des serveurs redit pourquoi.
        if (codeRefus(e)) void qc.invalidateQueries({ queryKey: cleModule(module), exact: true });
        // La réponse s'est perdue, pas forcément l'ordre : recommencer tout de suite poserait deux fois.
        if (!(e instanceof ApiError) || (e.status >= 500 && !codeRefus(e))) {
          return { ok: false, ton: 'attention', texte: SANS_REPONSE };
        }
        const passager = e.status === 409 || e.status === 429;
        return { ok: false, ton: passager ? 'attention' : 'danger', texte: messageErreur(e) };
      }
    },
    [module, serveur, qc],
  );

  /** Envoie depuis un endroit de la page : son suivi s'affiche là. */
  const agir = useCallback(
    async (endroit: string, action: string, donnees: object = {}): Promise<Issue> => {
      const poser = (s: Suivi) => setSuivis((l) => ({ ...l, [endroit]: s }));
      poser({ ton: 'cours', texte: 'Envoi au serveur' });
      const issue = await envoyer(action, donnees);
      poser(issue);
      return issue;
    },
    [envoyer],
  );

  return { ...flux, suivis, envoyer, agir, reessayer: () => relancer.current() };
}

export type Pont<R extends ReponsePont> = ReturnType<typeof usePont<R>>;
