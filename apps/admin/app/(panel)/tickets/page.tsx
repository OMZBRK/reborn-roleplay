'use client';

import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { useRouter } from 'next/navigation';
import { useEffect, useMemo, useState } from 'react';
import { usePrise } from '@/components/AssignmentBlock';
import { Garde } from '@/components/Garde';
import { MCAvatar } from '@/components/MCAvatar';
import { useAdresse } from '@/components/listes/adresse';
import { BadgeStatut } from '@/components/ui/Badge';
import { Button, ButtonLink, Mot } from '@/components/ui/Button';
import { DataTable, Pagination, type Colonne } from '@/components/ui/DataTable';
import { InputRecherche, Select } from '@/components/ui/Field';
import { PageHeader } from '@/components/ui/PageHeader';
import { EmptyState } from '@/components/ui/States';
import { Segmented } from '@/components/ui/Tabs';
import { useTicketsOuverts } from '@/lib/a-traiter';
import { api } from '@/lib/api';
import { useDroits } from '@/lib/droits';
import { attenteDepuis, dateHeure, ecouleDepuis, ilYa, pluriel } from '@/lib/format';
import { CATEGORIES_TICKET, LIBELLE_CATEGORIE_TICKET_LONG, libelleCategorie } from '@/lib/libelles';
import { SEUIL_TICKET_MS } from '@/lib/preferences';
import { STATUT_TICKET } from '@/lib/statuts';
import type { Paginated, TicketListItem, TicketStatus } from '@/lib/types';

/**
 * Modération › Tickets : « Ouverts » par défaut (ouverts et en cours), filtres
 * par catégorie et par « pris par » gardés dans l'adresse, rafraîchi toutes
 * les 30 s. « Traiter le suivant » ouvre le plus ancien ticket sans personne ;
 * « Prendre » prend et passe en cours. Avec la seule capacité `tickets.bug`
 * (développeur), l'API ne renvoie que les tickets « Bug ».
 */

type Onglet = 'OUVERTS' | 'RESOLVED' | 'CLOSED' | 'TOUS';
type FiltrePris = 'tous' | 'moi' | 'personne';

const PAR_PAGE = 50;
/** L'API ne filtre que par statut : un filtre porte sur les 200 plus récents. */
const MAX_FILTRE = 200;

const ONGLETS: Array<{ valeur: Onglet; label: string }> = [
  { valeur: 'OUVERTS', label: 'Ouverts' },
  { valeur: 'RESOLVED', label: 'Résolus' },
  { valeur: 'CLOSED', label: 'Fermés' },
  { valeur: 'TOUS', label: 'Tous' },
];

export default function TicketsPage() {
  return (
    <Garde capacites={['tickets.traiter', 'tickets.bug']}>
      <Tickets />
    </Garde>
  );
}

function Tickets() {
  const router = useRouter();
  const { moi, peut } = useDroits();
  const bugSeul = !peut('tickets.traiter');
  const { lire, ecrire } = useAdresse();
  const onglet = ONGLETS.find((o) => o.valeur === lire('onglet'))?.valeur ?? 'OUVERTS';
  const categorie = (!bugSeul && CATEGORIES_TICKET.find((c) => c === lire('categorie'))) || '';
  const pris: FiltrePris = lire('pris') === 'moi' ? 'moi' : lire('pris') === 'personne' ? 'personne' : 'tous';
  const [saisie, setSaisie] = useState('');
  const [page, setPage] = useState(0);
  const filtree = !!(saisie.trim() || categorie || pris !== 'tous');
  useEffect(() => setPage(0), [onglet, filtree]);

  const ouverts = useTicketsOuverts(true);
  const autres = useQuery({
    queryKey: ['admin', 'tickets', 'liste', onglet, filtree ? 'filtree' : page],
    queryFn: () => {
      const statut: TicketStatus | null = onglet === 'RESOLVED' || onglet === 'CLOSED' ? onglet : null;
      return api<Paginated<TicketListItem>>(
        `/admin/tickets?take=${filtree ? MAX_FILTRE : PAR_PAGE}&skip=${filtree ? 0 : page * PAR_PAGE}${statut ? `&status=${statut}` : ''}`,
      );
    },
    enabled: onglet !== 'OUVERTS',
    placeholderData: keepPreviousData,
    refetchInterval: 30_000,
  });
  const source = onglet === 'OUVERTS' ? ouverts : autres;

  const lignes = useMemo(() => {
    const terme = saisie.trim().toLowerCase();
    const base = [...(source.data?.items ?? [])];
    if (onglet === 'OUVERTS') {
      // Ouverts : le plus ancien d'abord (ce qui attend depuis longtemps en haut).
      base.sort((a, b) => a.createdAt.localeCompare(b.createdAt));
    }
    return base.filter((t) => {
      if (categorie && t.category !== categorie) return false;
      if (pris === 'moi' && t.assignee?.id !== moi?.id) return false;
      if (pris === 'personne' && t.assignee) return false;
      if (!terme) return true;
      return [t.subject, t.user.minecraftUsername, t.user.discordUsername ?? '', t.lastMessagePreview ?? '']
        .join(' ')
        .toLowerCase()
        .includes(terme);
    });
  }, [source.data, categorie, pris, saisie, moi, onglet]);

  const nbOuverts = ouverts.data?.total ?? null;
  const sansReponse = (ouverts.data?.items ?? []).filter(
    (t) => t.status === 'OPEN' && ecouleDepuis(t.createdAt) > SEUIL_TICKET_MS,
  ).length;

  // Le ticket à ouvrir d'un clic : le plus ancien sans personne, sinon le plus ancien des miens.
  const file = [...(ouverts.data?.items ?? [])].sort((a, b) => a.createdAt.localeCompare(b.createdAt));
  const suivant = file.find((t) => !t.assignee) ?? file.find((t) => moi && t.assignee?.id === moi.id);

  const colonnes: Colonne<TicketListItem>[] = [
    {
      cle: 'sujet',
      titre: 'Sujet',
      principal: true,
      souple: true,
      rendu: (t) => (
        <span className="two block min-w-0">
          <span className="block truncate" title={t.subject}>
            {t.subject}
          </span>
          <span className="sub2 truncate font-normal" title={t.lastMessagePreview ?? undefined}>
            {libelleCategorie(t.category)}
            {t.lastMessagePreview && ` · ${t.lastMessagePreview}`}
          </span>
        </span>
      ),
    },
    {
      cle: 'joueur',
      titre: 'Joueur',
      serre: true,
      rendu: (t) => (
        <span className="who">
          <MCAvatar uuid={t.user.minecraftUsername} size={22} />
          <span className="truncate text-fg">{t.user.minecraftUsername}</span>
        </span>
      ),
    },
    { cle: 'statut', titre: 'Statut', serre: true, rendu: (t) => <BadgeStatut statut={STATUT_TICKET[t.status]} /> },
    {
      cle: 'attente',
      titre: 'Ouvert depuis',
      serre: true,
      rendu: (t) => {
        const retard = t.status === 'OPEN' && ecouleDepuis(t.createdAt) > SEUIL_TICKET_MS;
        const clos = t.status === 'RESOLVED' || t.status === 'CLOSED';
        return (
          <span className="two block">
            <span className={`tabular ${retard ? 'late' : ''}`} title={`Ouvert le ${dateHeure(t.createdAt)}`}>
              {clos ? ilYa(t.createdAt) : attenteDepuis(t.createdAt)}
            </span>
            <span className="sub2 max-md:hidden" title={`Dernière activité le ${dateHeure(t.updatedAt)}`}>
              actif {ilYa(t.updatedAt)}
            </span>
          </span>
        );
      },
    },
    {
      cle: 'pris',
      titre: 'Pris par',
      align: 'droite',
      serre: true,
      rendu: (t) => <PrisOuPrendre t={t} moiId={moi?.id} />,
    },
  ];

  return (
    <div className="page">
      <PageHeader
        titre="Tickets"
        sousTitre={
          nbOuverts !== null ? (
            <>
              <b>{pluriel(nbOuverts, 'ticket')} ouvert{nbOuverts > 1 ? 's' : ''}</b>
              {sansReponse > 0 && <> · {sansReponse} sans prise en charge depuis plus de 24 h</>}
              {bugSeul && ' · ton grade traite les tickets « Bug »'}
            </>
          ) : (
            'Demandes des joueurs'
          )
        }
        actions={
          suivant && (
            <ButtonLink href={`/tickets/${suivant.id}`} variante="primary" icone="ticket">
              Traiter le suivant
            </ButtonLink>
          )
        }
      />

      <div className="mb-4 flex flex-wrap items-center gap-3">
        <Segmented<Onglet>
          label="Tickets affichés"
          valeur={onglet}
          onChange={(v) => ecrire({ onglet: v === 'OUVERTS' ? null : v })}
          options={ONGLETS.map((o) => (o.valeur === 'OUVERTS' ? { ...o, n: nbOuverts } : o))}
        />
        {!bugSeul && (
          <Select
            aria-label="Catégorie"
            value={categorie}
            onChange={(e) => ecrire({ categorie: e.target.value })}
            className="max-md:!w-[calc(54%-6px)] md:!w-48"
          >
            <option value="">Catégorie : toutes</option>
            {CATEGORIES_TICKET.map((c) => (
              <option key={c} value={c}>
                {LIBELLE_CATEGORIE_TICKET_LONG[c]}
              </option>
            ))}
          </Select>
        )}
        <Select
          aria-label="Pris par"
          value={pris}
          onChange={(e) => ecrire({ pris: e.target.value === 'tous' ? null : e.target.value })}
          className={bugSeul ? 'md:!w-40' : 'max-md:!w-[calc(46%-6px)] md:!w-40'}
        >
          <option value="tous">Pris par : tous</option>
          <option value="moi">Pris par : moi</option>
          <option value="personne">Sans personne</option>
        </Select>
        <InputRecherche
          value={saisie}
          onChange={(e) => setSaisie(e.target.value)}
          placeholder="Titre ou joueur"
          aria-label="Rechercher un ticket dans la liste"
          raccourci="/"
          conteneur="w-full md:ml-auto md:w-auto md:min-w-44 md:max-w-72 md:flex-1"
        />
      </div>

      <DataTable<TicketListItem>
        label="Tickets"
        colonnes={colonnes}
        lignes={lignes}
        cle={(t) => t.id}
        chargement={source.isLoading}
        erreur={source.error as Error | null}
        onReessayer={() => void source.refetch()}
        onOuvrir={(t) => router.push(`/tickets/${t.id}`)}
        estAttenue={(t) => t.status === 'RESOLVED' || t.status === 'CLOSED'}
        vide={
          <EmptyState
            icone="ticket"
            titre={
              filtree
                ? 'Aucun ticket ne correspond aux filtres.'
                : onglet === 'OUVERTS'
                  ? 'Aucun ticket ouvert.'
                  : 'Aucun ticket dans cet onglet.'
            }
            aide={!filtree && onglet === 'OUVERTS' ? 'Les tickets ouverts depuis le launcher arrivent ici.' : undefined}
            action={
              filtree ? (
                <Button
                  onClick={() => {
                    setSaisie('');
                    ecrire({ categorie: null, pris: null });
                  }}
                >
                  Effacer les filtres
                </Button>
              ) : undefined
            }
          />
        }
        pied={
          lignes.length === 0 ? undefined : onglet === 'OUVERTS' ? (
            <span>Le plus ancien d’abord · rafraîchi toutes les 30 s</span>
          ) : filtree ? (
            <span>
              {pluriel(lignes.length, 'ticket')} parmi les {MAX_FILTRE} plus récents
            </span>
          ) : autres.data && autres.data.total > 0 ? (
            <Pagination page={page} total={autres.data.total} parPage={PAR_PAGE} onPage={setPage} occupe={autres.isFetching} />
          ) : undefined
        }
      />
    </div>
  );
}

function PrisOuPrendre({ t, moiId }: { t: TicketListItem; moiId?: string }) {
  const { prendre } = usePrise('tickets', t.id, { statutTicket: t.status });
  if (t.assignee) {
    return (
      <span className="who text-fg-2 md:justify-end">
        <MCAvatar uuid={t.assignee.minecraftUuid} size={22} />
        <span className="truncate">{t.assignee.id === moiId ? 'Toi' : t.assignee.minecraftUsername}</span>
      </span>
    );
  }
  if (t.status === 'RESOLVED' || t.status === 'CLOSED') return <span className="text-fg-3">—</span>;
  return (
    <Mot enCours={prendre.isPending} onClick={() => prendre.mutate(false)} aria-label={`Prendre : ${t.subject}`}>
      Prendre
    </Mot>
  );
}
