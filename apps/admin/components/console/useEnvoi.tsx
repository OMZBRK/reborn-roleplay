'use client';

import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useCallback, useState } from 'react';
import { useConfirm } from '@/components/ui/Dialog';
import { messageErreur } from '@/components/ui/States';
import { api } from '@/lib/api';
import { pluriel } from '@/lib/format';
import { libelleServeur } from '@/lib/libelles';
import styles from './console.module.css';
import { codeRefus, enCours, type CommandeEnvoyee } from './types';

export const CLE_SERVEURS = ['admin', 'console'] as const;

/** Dernier envoi : suivi jusqu'à son issue, ou refusé avant de partir. */
export type DernierEnvoi =
  | { id: string; commande: string; refus?: undefined }
  | { id?: undefined; commande: string; refus: string };

/** Commandes tapées, par serveur : gardées d'une page à l'autre, oubliées au rechargement. */
const TAPEES = new Map<string, string[]>();
export const tapees = (serveur: string): readonly string[] => TAPEES.get(serveur) ?? [];

/** Ce qui va se passer, dit avant l'envoi d'une commande sensible. */
const RISQUES: Array<[RegExp, string]> = [
  [/^(\S+:)?(stop|restart)\b/, 'Le serveur va s’arrêter et tous les joueurs seront déconnectés.'],
  [/^(\S+:)?(reload|rl)\b/, 'Tous les plugins vont être rechargés d’un coup, ce qui peut les casser.'],
  [/^(\S+:)?mv ?(delete|remove|regen)\b/, 'Un monde entier peut être perdu.'],
  [/@a\b/, 'Elle vise tous les joueurs connectés.'],
  [/@e\b/, 'Elle vise toutes les entités du serveur, joueurs compris.'],
  [/^(\S+:)?ban\b/, 'Le joueur ne pourra plus se connecter.'],
  [/^(\S+:)?clear\b/, 'L’inventaire visé sera vidé.'],
  [/^(\S+:)?kill\b/, 'La cible va mourir.'],
];

/** Envoi des commandes à un serveur, confirmation des sensibles, suivi de l'issue. */
export function useEnvoi(serveur: string, joueurs: number | null, historiqueOuvert: boolean) {
  const { confirmer } = useConfirm();
  const qc = useQueryClient();
  const [dernier, setDernier] = useState<DernierEnvoi | null>(null);
  const [occupe, setOccupe] = useState(false);

  const historique = useQuery({
    queryKey: [...CLE_SERVEURS, serveur, 'commandes'],
    queryFn: () =>
      api<{ commandes: CommandeEnvoyee[] }>(`/admin/console/${encodeURIComponent(serveur)}/commandes?limite=50`),
    enabled: historiqueOuvert || !!dernier?.id,
    staleTime: 0,
    // Chaque seconde tant que l'issue manque, puis plus rien (ou doucement, volet ouvert).
    refetchInterval: ({ state }) => {
      const suivie = state.data?.commandes.find((c) => c.id === dernier?.id);
      if (dernier?.id && (!suivie || enCours(suivie.etat))) return 1_000;
      return historiqueOuvert ? 5_000 : false;
    },
  });

  const envoyer = useCallback(
    async (commande: string): Promise<boolean> => {
      const poster = (confirme: boolean) =>
        api<{ id: string; commande: string }>(`/admin/console/${encodeURIComponent(serveur)}/commandes`, {
          method: 'POST',
          body: { commande, ...(confirme && { confirme }) },
        });
      setOccupe(true);
      try {
        let envoi: { id: string; commande: string };
        try {
          envoi = await poster(false);
        } catch (e) {
          if (codeRefus(e) !== 'CONFIRMATION_REQUISE') throw e;
          const propre = commande.trim().replace(/^\/+/, '');
          const oui = await confirmer({
            titre: 'Envoyer cette commande ?',
            message: RISQUES.find(([motif]) => motif.test(propre.toLowerCase()))?.[1] ?? 'Cette commande est sensible.',
            contenu: (
              <>
                <code className={styles.apercu}>/{propre}</code>
                <div className="text-fg-2">
                  Serveur <b className="font-semibold text-fg">{libelleServeur(serveur)}</b>
                  {joueurs !== null && ` · ${pluriel(joueurs, 'joueur')} en ligne`}
                </div>
              </>
            ),
            confirmer: 'Envoyer la commande',
            danger: true,
          });
          if (!oui) return false;
          envoi = await poster(true);
        }
        const deja = tapees(serveur).filter((c) => c !== envoi.commande);
        TAPEES.set(serveur, [...deja, envoi.commande].slice(-50));
        setDernier({ id: envoi.id, commande: envoi.commande });
        void qc.invalidateQueries({ queryKey: [...CLE_SERVEURS, serveur, 'commandes'] });
        return true;
      } catch (e) {
        setDernier({ commande: commande.trim(), refus: messageErreur(e) });
        // Droit d'envoi perdu entre-temps : la liste des serveurs redit pourquoi.
        if (codeRefus(e)) void qc.invalidateQueries({ queryKey: CLE_SERVEURS, exact: true });
        return false;
      } finally {
        setOccupe(false);
      }
    },
    [serveur, joueurs, confirmer, qc],
  );

  return {
    envoyer,
    occupe,
    dernier,
    /** Issue du dernier envoi, dès que l'API la connaît. */
    issue: historique.data?.commandes.find((c) => c.id === dernier?.id) ?? null,
    historique,
  };
}
