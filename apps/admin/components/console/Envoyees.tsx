'use client';

import type { UseQueryResult } from '@tanstack/react-query';
import { Badge } from '@/components/ui/Badge';
import { Mot } from '@/components/ui/Button';
import { Drawer } from '@/components/ui/Dialog';
import { Chargement, EmptyState, ErrorState } from '@/components/ui/States';
import { dateHeure, ilYa } from '@/lib/format';
import { libelleServeur } from '@/lib/libelles';
import styles from './console.module.css';
import { ISSUES, direIssue, type CommandeEnvoyee } from './types';

/** « Commandes envoyées » : qui, quoi, quand, et ce que ça a donné. */
export function Envoyees({
  ouvert,
  onFermer,
  serveur,
  historique,
  onReprendre,
}: {
  ouvert: boolean;
  onFermer: () => void;
  serveur: string;
  historique: UseQueryResult<{ commandes: CommandeEnvoyee[] }>;
  /** Remet la commande dans le champ, sans l'envoyer. Absent : pas de droit d'envoi. */
  onReprendre?: (commande: string) => void;
}) {
  const { data, error, refetch } = historique;
  return (
    <Drawer
      ouvert={ouvert}
      onFermer={onFermer}
      large
      titre="Commandes envoyées"
      description={`Depuis le panel, serveur ${libelleServeur(serveur)}`}
    >
      {data ? (
        data.commandes.length === 0 ? (
          <EmptyState icone="square-terminal" titre="Aucune commande envoyée pour l’instant." />
        ) : (
          <ul className={styles.envoyees}>
            {data.commandes.map((c) => {
              const quand = new Date(c.t).toISOString();
              return (
                <li key={c.id}>
                  <div className="min-w-0 flex-1">
                    <code className="mono text-fg">/{c.commande}</code>
                    <div className={styles.meta}>
                      <span>{c.acteur}</span>
                      <span title={dateHeure(quand)}>{ilYa(quand)}</span>
                      <Badge ton={ISSUES[c.etat].ton}>{direIssue(c)}</Badge>
                    </div>
                  </div>
                  {onReprendre && (
                    <Mot onClick={() => onReprendre(c.commande)} title="Remettre dans le champ, sans envoyer">
                      Reprendre
                    </Mot>
                  )}
                </li>
              );
            })}
          </ul>
        )
      ) : error ? (
        <ErrorState erreur={error} onReessayer={() => void refetch()} />
      ) : (
        <Chargement lignes={4} />
      )}
    </Drawer>
  );
}
