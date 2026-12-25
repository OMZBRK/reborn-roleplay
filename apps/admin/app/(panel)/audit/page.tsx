'use client';

import { keepPreviousData, useQuery } from '@tanstack/react-query';
import Link from 'next/link';
import { useState } from 'react';
import { DetailJournal } from '@/components/DetailJournal';
import { Garde } from '@/components/Garde';
import { useAdresse } from '@/components/listes/adresse';
import { OngletsListe } from '@/components/listes/OngletsListe';
import { Button } from '@/components/ui/Button';
import { ListeKV } from '@/components/ui/Card';
import { DataTable, Pagination, type Colonne } from '@/components/ui/DataTable';
import { Drawer } from '@/components/ui/Dialog';
import { Select } from '@/components/ui/Field';
import { Icone } from '@/components/ui/Icone';
import { PageHeader } from '@/components/ui/PageHeader';
import { EmptyState } from '@/components/ui/States';
import { Chip } from '@/components/ui/Tabs';
import { useNomsJoueurs } from '@/lib/a-traiter';
import { api } from '@/lib/api';
import { useDroits } from '@/lib/droits';
import { dateHeure, ilYa, pluriel } from '@/lib/format';
import { FAMILLES_AUDIT, LIBELLE_SOURCE, libelleAction, libelleCible, libelleSource } from '@/lib/libelles';
import type { AuditLogItem, Paginated } from '@/lib/types';

/**
 * Modération › Journal : les actions sensibles du staff, inscrites avec une
 * chaîne d'empreintes (modifier une entrée casse la chaîne en aval). Libellés
 * français, liens vers les entités, détail mis en forme dans un tiroir.
 * Filtres gardés dans l'adresse : personne (clic sur un nom), famille
 * d'action, source.
 */

const PAR_PAGE = 50;
const SOURCES = ['panel', 'discord', 'launcher', 'game', 'system'] as const;
type Source = 'toutes' | (typeof SOURCES)[number];

export default function JournalPage() {
  return (
    <Garde capacites={['audit.voir']}>
      <Journal />
    </Garde>
  );
}

/** Lien vers l'entité visée (« whitelist:<id> », « ticket:<id> »…). */
function LienEntite({ entite, discret = false }: { entite: string | null; discret?: boolean }) {
  if (!entite) return null;
  const i = entite.indexOf(':');
  const genre = i > 0 ? entite.slice(0, i) : '';
  const id = i > 0 ? entite.slice(i + 1) : entite;
  const lien =
    genre === 'whitelist'
      ? { href: `/whitelist/${id}`, label: 'Candidature' }
      : genre === 'ticket'
        ? { href: `/tickets/${id}`, label: 'Ticket' }
        : genre === 'douane-seance'
          ? { href: `/douane/${id}`, label: 'Séance de douane' }
          : null;
  if (lien) {
    return (
      <Link href={lien.href} className={discret ? 'cible lien-discret text-fg-2' : 'lien'}>
        {lien.label}
      </Link>
    );
  }
  if (genre === 'file' || genre === 'dir' || genre === 'nexo')
    return <span className="mono text-fg-3 [overflow-wrap:anywhere]">{id}</span>;
  return <span className="text-fg-3">{libelleCible(genre, id)}</span>;
}

function Journal() {
  const { lire, ecrire } = useAdresse();
  const famille = FAMILLES_AUDIT.find((f) => f.prefixe === lire('famille'))?.prefixe ?? '';
  const source: Source = SOURCES.find((s) => s === lire('source')) ?? 'toutes';
  const acteurId = lire('acteur');
  const [page, setPage] = useState(0);
  const filtrer = (valeurs: Record<string, string | null>) => {
    ecrire(valeurs);
    setPage(0);
  };
  const [detail, setDetail] = useState<AuditLogItem | null>(null);
  const { peut } = useDroits();

  const { data, isLoading, isFetching, error, refetch } = useQuery({
    queryKey: ['admin', 'audit', famille, source, acteurId ?? '', page],
    queryFn: () => {
      const qs = new URLSearchParams();
      if (famille) qs.set('action', `${famille}.`);
      if (source !== 'toutes') qs.set('source', source);
      if (acteurId) qs.set('actor', acteurId);
      qs.set('skip', String(page * PAR_PAGE));
      qs.set('take', String(PAR_PAGE));
      return api<Paginated<AuditLogItem>>(`/admin/audit?${qs}`);
    },
    placeholderData: keepPreviousData,
    refetchInterval: 30_000,
  });

  // Aucune entrée sous ces filtres : le nom vient de la fiche du joueur.
  const dansLaPage = data?.items.find((a) => a.actor.id === acteurId)?.actor.username;
  const fiches = useNomsJoueurs(acteurId ? [acteurId] : [], peut('joueurs.voir') && !!data && !dansLaPage);
  const acteur = dansLaPage ?? (acteurId && fiches.get(acteurId)?.pseudo) ?? '…';

  const colonnes: Colonne<AuditLogItem>[] = [
    {
      cle: 'quand',
      titre: 'Quand',
      serre: true,
      rendu: (a) => <span title={dateHeure(a.createdAt)}>{ilYa(a.createdAt)}</span>,
    },
    {
      cle: 'qui',
      titre: 'Qui',
      serre: true,
      rendu: (a) => (
        <button
          type="button"
          onClick={() => filtrer({ acteur: a.actor.id })}
          title="Voir seulement ses actions"
          className="cible lien-discret text-fg"
        >
          {a.actor.username}
        </button>
      ),
    },
    {
      cle: 'action',
      titre: 'Action',
      principal: true,
      rendu: (a) => (
        <span className="block md:min-w-52" title={a.action}>
          {libelleAction(a.action)}
        </span>
      ),
    },
    {
      cle: 'cible',
      titre: 'Cible',
      souple: true,
      rendu: (a) => (
        <span className="inline-flex flex-wrap items-center gap-x-2">
          {a.targetUser && (
            <Link href={`/players/${a.targetUser.id}`} className="cible text-fg lien-discret">
              {a.targetUser.username}
            </Link>
          )}
          <LienEntite entite={a.targetEntity} discret />
        </span>
      ),
    },
    { cle: 'source', titre: 'Source', serre: true, cacherEtroit: true, rendu: (a) => libelleSource(a.source) },
  ];

  return (
    <div className="page">
      <PageHeader
        titre="Journal"
        sousTitre={
          data ? (
            <>
              <b>{pluriel(data.total, 'entrée')}</b> · actions sensibles du staff, impossibles à modifier
            </>
          ) : (
            'Actions sensibles du staff, impossibles à modifier'
          )
        }
      />

      <div className="mb-4 flex flex-wrap items-center gap-3">
        <OngletsListe<Source>
          label="Source"
          classeEtroit="!w-[calc(50%-6px)]"
          valeur={source}
          onChange={(s) => filtrer({ source: s === 'toutes' ? null : s })}
          options={[
            { valeur: 'toutes', label: 'Toutes', etroit: 'Source : toutes' },
            ...SOURCES.map((s) => ({ valeur: s, label: LIBELLE_SOURCE[s]! })),
          ]}
        />
        <Select
          aria-label="Famille d’action"
          value={famille}
          onChange={(e) => filtrer({ famille: e.target.value })}
          className="max-md:!w-[calc(50%-6px)] md:!w-52"
        >
          <option value="">Action : toutes</option>
          {FAMILLES_AUDIT.map((f) => (
            <option key={f.prefixe} value={f.prefixe}>
              {f.label}
            </option>
          ))}
        </Select>
        {acteurId && (
          <Chip actif onClick={() => filtrer({ acteur: null })}>
            Par {acteur} <Icone nom="x" taille={13} label="Retirer le filtre" />
          </Chip>
        )}
        {isFetching && data && <span className="spin text-fg-3" aria-label="Mise à jour" />}
      </div>

      <DataTable<AuditLogItem>
        label="Journal des actions du staff"
        colonnes={colonnes}
        lignes={data?.items}
        cle={(a) => a.id}
        chargement={isLoading}
        erreur={error as Error | null}
        onReessayer={() => void refetch()}
        onOuvrir={setDetail}
        vide={
          <EmptyState
            icone="history"
            titre={famille || acteurId || source !== 'toutes' ? 'Rien au journal pour ces filtres.' : 'Rien au journal.'}
            action={
              famille || acteurId || source !== 'toutes' ? (
                <Button onClick={() => filtrer({ famille: null, acteur: null, source: null })}>Effacer les filtres</Button>
              ) : undefined
            }
          />
        }
        pied={
          data && data.total > 0 ? (
            <Pagination page={page} total={data.total} parPage={PAR_PAGE} onPage={setPage} occupe={isFetching} />
          ) : undefined
        }
      />

      <Drawer
        ouvert={!!detail}
        onFermer={() => setDetail(null)}
        titre={detail ? libelleAction(detail.action) : ''}
        description={detail ? `${dateHeure(detail.createdAt)} · ${libelleSource(detail.source)}` : undefined}
      >
        {detail && (
          <>
            <ListeKV
              largeur={140}
              lignes={[
                { cle: 'qui', label: 'Par', valeur: detail.actor.username },
                detail.targetUser
                  ? {
                      cle: 'cible',
                      label: 'Joueur',
                      valeur: (
                        <Link href={`/players/${detail.targetUser.id}`} className="lien">
                          {detail.targetUser.username}
                        </Link>
                      ),
                    }
                  : null,
                detail.targetEntity && !detail.targetEntity.startsWith('user:')
                  ? { cle: 'entite', label: 'Élément', valeur: <LienEntite entite={detail.targetEntity} /> }
                  : null,
                { cle: 'code', label: 'Code', valeur: <span className="mono text-fg-3">{detail.action}</span> },
              ]}
            />
            <DetailJournal valeur={detail.metadata} />
          </>
        )}
      </Drawer>
    </div>
  );
}
