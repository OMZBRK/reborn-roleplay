'use client';

import { useQuery } from '@tanstack/react-query';
import { Badge } from '@/components/ui/Badge';
import { Drawer } from '@/components/ui/Dialog';
import { Icone } from '@/components/ui/Icone';
import { Chargement, EmptyState, ErrorState } from '@/components/ui/States';
import { api } from '@/lib/api';
import { dateHeure, ilYa } from '@/lib/format';
import { libelleServeur } from '@/lib/libelles';
import styles from './creatures.module.css';
import { ISSUES_ORDRE, type OrdreEnvoye } from './types';
import { CLE_CREATURES, type Suivi } from './useCreatures';

/** Ce que devient le dernier geste, là où il a été fait : « Envoi », puis la phrase du serveur. */
export function LigneSuivi({ suivi }: { suivi: Suivi | undefined }) {
  if (!suivi) return null;
  return (
    <div className={styles.suivi} data-ton={suivi.ton} role="status">
      {suivi.ton === 'cours' ? (
        <span className="spin" aria-hidden />
      ) : (
        <Icone nom={suivi.ton === 'succes' ? 'circle-check' : 'triangle-alert'} taille={16} />
      )}
      <span>{suivi.texte}</span>
    </div>
  );
}

/** « Ordres envoyés » : qui, quoi, quand, et ce que ça a donné. */
export function OrdresEnvoyes({ serveur, onFermer }: { serveur: string; onFermer: () => void }) {
  const { data, error, refetch } = useQuery({
    queryKey: [...CLE_CREATURES, serveur, 'ordres'],
    queryFn: () => api<{ ordres: OrdreEnvoye[] }>(`/admin/creatures/${encodeURIComponent(serveur)}/ordres?limite=50`),
    staleTime: 0,
    refetchInterval: 3_000,
  });
  return (
    <Drawer
      ouvert
      onFermer={onFermer}
      large
      titre="Ordres envoyés"
      description={`Depuis le panel, serveur ${libelleServeur(serveur)}`}
    >
      {!data && error ? (
        <ErrorState erreur={error} onReessayer={() => void refetch()} />
      ) : !data ? (
        <Chargement lignes={4} />
      ) : data.ordres.length === 0 ? (
        <EmptyState icone="paw-print" titre="Aucun ordre envoyé pour l’instant." />
      ) : (
        <ul className={styles.ordres}>
          {data.ordres.map((o) => {
            const quand = new Date(o.t).toISOString();
            const { ton, label } = ISSUES_ORDRE[o.etat] ?? ISSUES_ORDRE.sans_reponse;
            return (
              <li key={o.id}>
                <div className="font-medium text-fg">{o.resume}</div>
                <div className={styles.meta}>
                  <span>{o.acteur}</span>
                  <span title={dateHeure(quand)}>{ilYa(quand)}</span>
                  <Badge ton={ton}>{o.detail ?? label}</Badge>
                </div>
              </li>
            );
          })}
        </ul>
      )}
    </Drawer>
  );
}
