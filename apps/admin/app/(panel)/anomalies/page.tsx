'use client';

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import Link from 'next/link';
import { useMemo, useState } from 'react';
import { toast } from 'sonner';
import { Garde } from '@/components/Garde';
import { MCAvatar } from '@/components/MCAvatar';
import { Button, Mot } from '@/components/ui/Button';
import { DataTable, type Colonne } from '@/components/ui/DataTable';
import { Icone } from '@/components/ui/Icone';
import { PageHeader } from '@/components/ui/PageHeader';
import { Callout, EmptyState, messageErreur } from '@/components/ui/States';
import { Segmented } from '@/components/ui/Tabs';
import { useNomsJoueurs } from '@/lib/a-traiter';
import { api } from '@/lib/api';
import { useDroits } from '@/lib/droits';
import { dateHeure, ilYa, pluriel } from '@/lib/format';
import type { IpAnomalie, LoginAnomaly } from '@/lib/types';

/**
 * Modération › Sécurité : connexions suspectes, avec lien vers la fiche du
 * joueur, pays, IP masquée. La liste n'apporte plus l'IP au
 * navigateur : « Afficher » lit l'adresse de CETTE connexion par une route
 * journalisée (`anomaly.ip.view`, cible = la connexion) ; « Marquer vue » par
 * ligne ou sur une sélection. Réservé aux administrateurs.
 */

type Filtre = 'avoir' | 'vues' | 'toutes';

export default function SecuritePage() {
  return (
    <Garde capacites={['securite.voir']}>
      <Securite />
    </Garde>
  );
}

function Securite() {
  const qc = useQueryClient();
  const { peut } = useDroits();
  const [filtre, setFiltre] = useState<Filtre>('avoir');
  const [selection, setSelection] = useState<string[]>([]);
  const [revelees, setRevelees] = useState<Record<string, IpAnomalie>>({});

  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['admin', 'anomalies', 'toutes'],
    queryFn: () => api<LoginAnomaly[]>('/admin/anomalies'),
    refetchInterval: 30_000,
  });
  // Éteinte sur l'API (REBORN_GEO_IP), rien de nouveau n'arrive ici : le dire.
  const { data: detection } = useQuery({
    queryKey: ['admin', 'anomalies', 'detection'],
    queryFn: () => api<{ parPays: boolean }>('/admin/anomalies/detection'),
    staleTime: 5 * 60_000,
  });
  const eteinte = detection?.parPays === false;
  const noms = useNomsJoueurs((data ?? []).map((a) => a.userId), peut('joueurs.voir'));

  const lignes = useMemo(
    () =>
      (data ?? []).filter((a) =>
        filtre === 'avoir' ? !a.acknowledged : filtre === 'vues' ? a.acknowledged : true,
      ),
    [data, filtre],
  );
  const aVoir = (data ?? []).filter((a) => !a.acknowledged).length;
  const choisissables = lignes.filter((a) => !a.acknowledged).map((a) => a.id);

  const caseLigne = (a: LoginAnomaly, classe = '') =>
    a.acknowledged ? null : (
      <input
        type="checkbox"
        className={`check ${classe}`}
        aria-label={`Sélectionner la connexion de ${noms.get(a.userId)?.pseudo ?? 'ce joueur'}`}
        checked={selection.includes(a.id)}
        onChange={(e) => setSelection((s) => (e.target.checked ? [...s, a.id] : s.filter((x) => x !== a.id)))}
      />
    );

  const marquer = useMutation({
    mutationFn: async (ids: string[]) => {
      for (const id of ids) await api(`/admin/anomalies/${id}/ack`, { method: 'POST' });
    },
    onSuccess: (_d, ids) => {
      qc.invalidateQueries({ queryKey: ['admin', 'anomalies'] });
      setSelection([]);
      toast.success(ids.length > 1 ? `${ids.length} connexions marquées vues` : 'Connexion marquée vue');
    },
    onError: (e) => toast.error('Échec', { description: messageErreur(e) }),
  });

  // « Afficher » : l'adresse de cette connexion, lue à la demande ; l'API
  // l'inscrit au journal avant de la renvoyer.
  const reveler = useMutation({
    mutationFn: (a: LoginAnomaly) => api<IpAnomalie>(`/admin/anomalies/${a.id}/ip`),
    onSuccess: (ip, a) => setRevelees((r) => ({ ...r, [a.id]: ip })),
    onError: (e) => toast.error('Adresse non affichée', { description: messageErreur(e) }),
  });

  const colonnes: Colonne<LoginAnomaly>[] = [
    ...(choisissables.length > 0
      ? [
          {
            cle: 'sel',
            titre: (
              <input
                type="checkbox"
                className="check"
                aria-label="Tout sélectionner"
                checked={choisissables.every((x) => selection.includes(x))}
                onChange={(e) => setSelection(e.target.checked ? choisissables : [])}
              />
            ),
            largeur: '44px',
            cacherEtroit: true,
            rendu: (a: LoginAnomaly) => caseLigne(a),
          },
        ]
      : []),
    {
      cle: 'joueur',
      titre: 'Joueur',
      principal: true,
      serre: true,
      rendu: (a) => {
        const n = noms.get(a.userId);
        return (
          <span className="who">
            {caseLigne(a, 'md:hidden')}
            {n && <MCAvatar uuid={n.uuid} size={22} />}
            <Link href={`/players/${a.userId}?onglet=securite`} className="lien-discret truncate text-fg">
              {n?.pseudo ?? 'Ouvrir la fiche'}
            </Link>
          </span>
        );
      },
    },
    { cle: 'signal', titre: 'Signal', souple: true, rendu: (a) => <span className="text-fg">{a.reason}</span> },
    {
      cle: 'quand',
      titre: 'Quand',
      serre: true,
      rendu: (a) => (
        <span className="two block" title={dateHeure(a.createdAt)}>
          {ilYa(a.createdAt)}
          <span className="sub2 hidden md:@max-[880px]:block">{a.country ?? 'pays inconnu'}</span>
        </span>
      ),
    },
    { cle: 'pays', titre: 'Pays', serre: true, rendu: (a) => a.country ?? <span className="text-fg-3">inconnu</span> },
    {
      cle: 'ip',
      titre: 'Adresse IP',
      serre: true,
      rendu: (a) =>
        !a.ipConnue ? (
          <span className="text-fg-3">aucune</span>
        ) : revelees[a.id] ? (
          <span className="mono">{revelees[a.id]!.ip ?? 'aucune'}</span>
        ) : (
          <span className="inline-flex items-center gap-3 whitespace-nowrap">
            <span className="mono text-fg-3 max-md:hidden md:@max-[880px]:hidden" role="img" aria-label="Adresse masquée">
              ••••••••
            </span>
            {peut('joueurs.ip') && (
              <Mot
                ton="neutre"
                onClick={() => reveler.mutate(a)}
                enCours={reveler.isPending && reveler.variables?.id === a.id}
              >
                {!(reveler.isPending && reveler.variables?.id === a.id) && <Icone nom="eye" taille={14} />}
                Afficher
              </Mot>
            )}
          </span>
        ),
    },
    {
      cle: 'statut',
      titre: 'Suivi',
      serre: true,
      align: 'droite',
      rendu: (a) =>
        a.acknowledged ? (
          <span className="text-fg-3">Vue</span>
        ) : (
          <Mot onClick={() => marquer.mutate([a.id])} disabled={marquer.isPending}>
            Marquer vue
          </Mot>
        ),
    },
  ];

  return (
    <div className="page">
      <PageHeader
        titre="Sécurité"
        sousTitre={
          data ? (
            <>
              <b>{pluriel(aVoir, 'connexion suspecte', 'connexions suspectes')}</b> à voir
            </>
          ) : (
            'Connexions suspectes'
          )
        }
      />

      {eteinte && (
        <div className="mb-4">
          <Callout ton="neutre">
            La détection par pays est éteinte : les connexions depuis un nouveau pays ne sont pas signalées.
          </Callout>
        </div>
      )}

      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <Segmented<Filtre>
          label="Connexions affichées"
          valeur={filtre}
          onChange={(f) => {
            setFiltre(f);
            setSelection([]);
          }}
          options={[
            { valeur: 'avoir', label: 'À voir', n: data ? aVoir : null },
            { valeur: 'vues', label: 'Vues' },
            { valeur: 'toutes', label: 'Toutes' },
          ]}
        />
        {selection.length > 0 && (
          <div className="flex items-center gap-2 text-[14px] text-fg-2 max-sm:w-full">
            <span className="mr-auto pr-1">{pluriel(selection.length, 'sélectionnée')}</span>
            <Button variante="ghost" onClick={() => setSelection([])}>
              Annuler
            </Button>
            <Button variante="primary" enCours={marquer.isPending} onClick={() => marquer.mutate(selection)}>
              Marquer vues
            </Button>
          </div>
        )}
      </div>

      <div className="@container md:@max-[880px]:[&_:is(th,td):nth-last-child(3):not([colspan])]:hidden">
        <DataTable<LoginAnomaly>
          label="Connexions suspectes"
          colonnes={colonnes}
          lignes={lignes}
          cle={(a) => a.id}
          chargement={isLoading}
          erreur={error as Error | null}
          onReessayer={() => void refetch()}
          estAttenue={(a) => a.acknowledged}
          vide={<EmptyState icone="shield" titre="Rien à signaler." aide={eteinte ? undefined : 'Une connexion depuis un nouveau pays apparaît ici.'} />}
          pied={
            lignes.length > 0 ? <span>Chaque affichage d’une adresse IP est inscrit au journal.</span> : undefined
          }
        />
      </div>
    </div>
  );
}
