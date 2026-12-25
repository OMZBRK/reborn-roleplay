'use client';

import { useState } from 'react';
import { Badge } from '@/components/ui/Badge';
import { BoutonIcone, Mot } from '@/components/ui/Button';
import { DataTable, type Colonne } from '@/components/ui/DataTable';
import { Icone } from '@/components/ui/Icone';
import { EmptyState } from '@/components/ui/States';
import { Segmented } from '@/components/ui/Tabs';
import { CANAL_LIBELLE, type Canal, type StaffDiscordMessage } from '@/lib/discord';
import { dateHeure, ilYa } from '@/lib/format';
import type { TonBadge } from '@/lib/statuts';

export const STATUT_ANNONCE: Record<StaffDiscordMessage['statut'], { label: string; ton: TonBadge }> = {
  brouillon: { label: 'Brouillon', ton: 'vide' },
  publie: { label: 'Publié', ton: 'succes' },
  retire: { label: 'Retiré', ton: 'danger' },
};

/** Annonces déjà écrites : brouillons, publiées, retirées. */
export function Historique({
  messages,
  canaux,
  chargement,
  rafraichit,
  erreur,
  onRafraichir,
  enEdition,
  retraitEnCours,
  onModifier,
  onRetirer,
}: {
  messages: StaffDiscordMessage[] | undefined;
  /** Salons ouverts au grade. */
  canaux: readonly Canal[];
  chargement: boolean;
  rafraichit: boolean;
  erreur: Error | null;
  onRafraichir: () => void;
  enEdition: string | null;
  retraitEnCours: boolean;
  onModifier: (m: StaffDiscordMessage) => void;
  onRetirer: (m: StaffDiscordMessage) => void;
}) {
  const [filtre, setFiltre] = useState<Canal | 'tous'>('tous');
  const lignes = (messages ?? []).filter((m) => canaux.includes(m.canal) && (filtre === 'tous' || m.canal === filtre));

  const colonnes: Colonne<StaffDiscordMessage>[] = [
    {
      cle: 'message',
      titre: 'Message',
      principal: true,
      souple: true,
      rendu: (m) => (
        <span className="flex min-w-0 items-center gap-2.5">
          <span className="h-4 w-1 flex-none rounded-full" style={{ background: m.couleur }} aria-hidden />
          <span className="truncate" title={m.titre}>
            {m.titre}
          </span>
        </span>
      ),
    },
    { cle: 'salon', titre: 'Salon', serre: true, rendu: (m) => CANAL_LIBELLE[m.canal] },
    {
      cle: 'statut',
      titre: 'Statut',
      serre: true,
      rendu: (m) => <Badge ton={STATUT_ANNONCE[m.statut].ton}>{STATUT_ANNONCE[m.statut].label}</Badge>,
    },
    {
      cle: 'auteur',
      titre: 'Auteur',
      serre: true,
      rendu: (m) => (
        <span className="two block">
          {m.auteur}
          {m.modifiePar && m.modifiePar !== m.auteur && <span className="sub2">modifié par {m.modifiePar}</span>}
        </span>
      ),
    },
    {
      cle: 'date',
      titre: 'Date',
      serre: true,
      rendu: (m) => {
        const d = m.publieLe ?? m.modifieLe;
        return <span title={dateHeure(d)}>{ilYa(d)}</span>;
      },
    },
    {
      cle: 'actions',
      titre: <span className="sr-only">Actions</span>,
      align: 'droite',
      serre: true,
      rendu: (m) => (
        <span className="flex items-center justify-end gap-2">
          {m.discordUrl && m.statut === 'publie' && (
            <a href={m.discordUrl} target="_blank" rel="noreferrer" className="btn btn-sm btn-ghost">
              Discord <Icone nom="external-link" taille={14} />
            </a>
          )}
          <Mot onClick={() => onModifier(m)}>{m.statut === 'retire' ? 'Republier' : 'Modifier'}</Mot>
          {m.statut !== 'retire' && (
            <Mot ton="danger" disabled={retraitEnCours} onClick={() => onRetirer(m)}>
              {m.statut === 'publie' ? 'Retirer' : 'Supprimer'}
            </Mot>
          )}
        </span>
      ),
    },
  ];

  return (
    <section className="sec">
      <div className="mb-3 flex flex-wrap items-center gap-3">
        <h2 className="eyebrow mr-auto">Historique</h2>
        <BoutonIcone
          icone="refresh-cw"
          label="Rafraîchir"
          variante="secondary"
          className="md:order-last"
          disabled={rafraichit}
          onClick={onRafraichir}
        />
        {canaux.length > 1 && (
          <Segmented<Canal | 'tous'>
            label="Filtrer par salon"
            valeur={filtre}
            onChange={setFiltre}
            options={[
              { valeur: 'tous', label: 'Tous' },
              ...canaux.map((c) => ({ valeur: c, label: CANAL_LIBELLE[c] })),
            ]}
          />
        )}
      </div>
      <DataTable<StaffDiscordMessage>
        label="Annonces"
        colonnes={colonnes}
        lignes={lignes}
        cle={(m) => m.id}
        ligneActive={enEdition}
        chargement={chargement}
        erreur={erreur}
        onReessayer={onRafraichir}
        vide={<EmptyState icone="megaphone" titre="Aucun message pour l’instant." />}
      />
    </section>
  );
}
