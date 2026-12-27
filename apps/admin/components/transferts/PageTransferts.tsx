'use client';

import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { taille } from '@/components/files/outils';
import { useAdresse } from '@/components/listes/adresse';
import { Button } from '@/components/ui/Button';
import { SectionTitre } from '@/components/ui/Card';
import { PageHeader } from '@/components/ui/PageHeader';
import { Chargement, EmptyState, ErrorState } from '@/components/ui/States';
import { Tabs } from '@/components/ui/Tabs';
import { api } from '@/lib/api';
import { useDroits } from '@/lib/droits';
import { CarteEnvoi } from './CarteEnvoi';
import { FenetreEnvoi } from './FenetreEnvoi';
import { CLE_TRANSFERTS, type Envoi, type Onglet, type Transferts } from './types';

/** Tout ce que voit la Direction, sans doublon : ma version d'un envoi passe devant celle des autres. */
function tous({ autres = [], recus, envoyes }: Transferts): Envoi[] {
  const parId = new Map([...autres, ...recus, ...envoyes].map((e) => [e.id, e]));
  return [...parId.values()].sort((a, b) => (b.envoyeLe ?? '').localeCompare(a.envoyeLe ?? ''));
}

const VIDES: Record<Onglet, string> = {
  recus: 'Aucun fichier ne t’attend.',
  envoyes: 'Tu n’as aucun envoi en cours.',
  tous: 'Personne n’a d’envoi en cours.',
};

/** Transferts : un dépôt de quelques jours entre membres de l'équipe, à la place de Discord ou d'un site tiers. */
export function PageTransferts() {
  const { peut } = useDroits();
  const { lire, ecrire } = useAdresse();
  const [envoi, setEnvoi] = useState(false);
  // `dataUpdatedAt` change à chaque relecture, même sans rien de neuf : les durées affichées avancent.
  const { data, error, refetch, dataUpdatedAt } = useQuery({
    queryKey: CLE_TRANSFERTS,
    queryFn: () => api<Transferts>('/admin/transferts'),
    refetchInterval: 30_000,
  });

  const demande = lire('onglet');
  const onglet: Onglet =
    demande === 'envoyes' || (demande === 'tous' && peut('transferts.gerer')) ? demande : 'recus';
  const listes = data && { recus: data.recus, envoyes: data.envoyes, tous: tous(data) };
  const dispo = (l: Envoi[]) => l.filter((e) => e.etat === 'DISPONIBLE');
  const enCours = listes && dispo(listes[onglet]);
  const effaces = listes?.[onglet].filter((e) => e.etat === 'EFFACE') ?? [];

  const lien = (cle: Onglet, label: string) => ({
    cle,
    label,
    n: listes && dispo(listes[cle]).length,
    href: cle === 'recus' ? '/transferts' : `/transferts?onglet=${cle}`,
    actif: onglet === cle,
  });
  const bouton = (
    <Button variante="primary" icone="upload" disabled={!data} onClick={() => setEnvoi(true)}>
      Envoyer des fichiers
    </Button>
  );

  return (
    <div className="page">
      <PageHeader
        titre="Transferts"
        sousTitre="Envoie des fichiers à l’équipe. Ils s’effacent une fois récupérés, ou au bout de 7 jours."
        actions={bouton}
      />
      <Tabs
        label="Transferts"
        onglets={[
          lien('recus', 'Reçus'),
          lien('envoyes', 'Envoyés'),
          ...(peut('transferts.gerer') ? [lien('tous', 'Tous')] : []),
        ]}
      />
      {error && (
        <div className="mb-4">
          <ErrorState erreur={error} onReessayer={() => void refetch()} />
        </div>
      )}
      {!data && !error && <Chargement lignes={4} />}
      {data && onglet === 'envoyes' && data.utilise > 0 && (
        <Place texte="Tes envois en cours" utilise={data.utilise} max={data.limites.personneMax} />
      )}
      {data?.total && onglet === 'tous' && (
        <Place texte="Espace occupé" utilise={data.total.utilise} max={data.total.max} />
      )}
      {enCours?.length === 0 && (
        <EmptyState
          icone={onglet === 'recus' ? 'inbox' : 'send'}
          titre={VIDES[onglet]}
          aide={onglet === 'recus' ? 'Ce que l’équipe t’envoie arrive ici.' : undefined}
        />
      )}
      {!!enCours?.length && (
        <ul className="stack">
          {enCours.map((e) => (
            <CarteEnvoi key={e.id} envoi={e} vue={onglet} maintenant={dataUpdatedAt} />
          ))}
        </ul>
      )}
      {effaces.length > 0 && (
        <section className="sec">
          <SectionTitre droite="Les fichiers sont effacés, la trace reste 30 jours.">Historique</SectionTitre>
          <ul className="stack">
            {effaces.map((e) => (
              <CarteEnvoi key={e.id} envoi={e} vue={onglet} maintenant={dataUpdatedAt} />
            ))}
          </ul>
        </section>
      )}
      {envoi && data && (
        <FenetreEnvoi
          limites={data.limites}
          onFermer={() => setEnvoi(false)}
          onEnvoye={() => {
            // L'adresse d'abord : elle prend la place de l'étape de la garde de sortie.
            ecrire({ onglet: 'envoyes' });
            setEnvoi(false);
          }}
        />
      )}
    </div>
  );
}

function Place({ texte, utilise, max }: { texte: string; utilise: number; max: number }) {
  return (
    <div className="fillbar mb-4">
      <span>
        {texte} : {taille(utilise)} sur {taille(max)}
      </span>
      <span className="fb" aria-hidden>
        <i style={{ width: `${Math.min(100, (utilise / max) * 100)}%` }} />
      </span>
    </div>
  );
}
