'use client';

import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { MCAvatar } from '@/components/MCAvatar';
import { CLE_TRANSFERTS, type Transferts } from '@/components/transferts/types';
import { SectionTitre } from '@/components/ui/Card';
import { PageHeader } from '@/components/ui/PageHeader';
import { Chargement, EmptyState, ErrorState } from '@/components/ui/States';
import { api } from '@/lib/api';
import { CarteMembre } from './CarteMembre';
import { FenetreJoindre } from './FenetreJoindre';
import { FenetreRealisation, FenetreTout } from './FenetreRealisation';
import { MaCarte } from './MaCarte';
import { CLE_AVANCEES, type Avancees, type Membre, type Realisation } from './types';

/** Avancées : une phrase par membre de l'équipe, et ce qu'il a fini. Ni statut, ni échéance. */
export function PageAvancees() {
  const [joindre, setJoindre] = useState(false);
  const [ouverte, setOuverte] = useState<{ r: Realisation; membre: Membre } | null>(null);
  const [tout, setTout] = useState<Membre | null>(null);
  // `dataUpdatedAt` change à chaque relecture, même sans rien de neuf : les durées affichées avancent.
  const { data, error, refetch, dataUpdatedAt } = useQuery({
    queryKey: CLE_AVANCEES,
    queryFn: () => api<Avancees>('/admin/avancees'),
    refetchInterval: 60_000,
  });
  // Les fichiers passent par les transferts : leurs limites valent ici.
  const depot = useQuery({
    queryKey: CLE_TRANSFERTS,
    queryFn: () => api<Transferts>('/admin/transferts'),
    enabled: joindre,
  });

  const gestes = {
    maintenant: dataUpdatedAt,
    onOuvrir: (r: Realisation, membre: Membre) => setOuverte({ r, membre }),
    onTout: setTout,
  };
  const presents = data?.equipe.filter((m) => m.texte || m.realisations.length > 0) ?? [];
  const muets = data?.equipe.filter((m) => !presents.includes(m)) ?? [];

  return (
    <div className="page">
      <PageHeader titre="Avancées" sousTitre="Sur quoi chacun travaille, et ce qu’il vient de finir." />
      {error && (
        <div className="mb-4">
          <ErrorState erreur={error} onReessayer={() => void refetch()} />
        </div>
      )}
      {!data && !error && <Chargement lignes={4} />}
      {data && (
        <>
          <MaCarte
            moi={data.moi}
            limites={data.limites}
            ouvertureDepot={joindre && depot.isFetching && !depot.data}
            onJoindre={() => setJoindre(true)}
            {...gestes}
          />
          {joindre && !depot.data && depot.error && (
            <div className="mt-4">
              <ErrorState erreur={depot.error} onReessayer={() => void depot.refetch()} />
            </div>
          )}
          <section className="sec">
            <SectionTitre>L’équipe</SectionTitre>
            {presents.length > 0 ? (
              <ul className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
                {presents.map((m) => (
                  <CarteMembre key={m.id} membre={m} {...gestes} />
                ))}
              </ul>
            ) : (
              <div className="card">
                <EmptyState icone="hammer" titre="Personne n’a encore rien indiqué." aide="Commence : une phrase suffit." />
              </div>
            )}
            {muets.length > 0 && (
              <div className="help mt-6 flex flex-wrap items-center gap-x-4 gap-y-2">
                <span>Rien d’indiqué :</span>
                {muets.map((m) => (
                  <span key={m.id} className="flex items-center gap-1.5">
                    <MCAvatar uuid={m.uuid ?? m.pseudo} size={20} className="opacity-70" />
                    {m.pseudo}
                  </span>
                ))}
              </div>
            )}
          </section>
          {tout && (
            <FenetreTout
              membre={tout}
              max={data.limites.parMembre}
              onOuvrir={gestes.onOuvrir}
              onFermer={() => setTout(null)}
            />
          )}
          {ouverte && <FenetreRealisation {...ouverte} onFermer={() => setOuverte(null)} />}
          {joindre && depot.data && (
            <FenetreJoindre
              depot={depot.data.limites}
              limites={data.limites}
              onFermer={() => setJoindre(false)}
            />
          )}
        </>
      )}
    </div>
  );
}
