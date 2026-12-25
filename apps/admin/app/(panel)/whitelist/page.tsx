'use client';

import { useRouter } from 'next/navigation';
import { useEffect, useState } from 'react';
import { AssigneeBadge, usePrise } from '@/components/AssignmentBlock';
import { Garde } from '@/components/Garde';
import { MCAvatar } from '@/components/MCAvatar';
import { LegendeSymboles, TrioParties } from '@/components/candidature/Symboles';
import { useAdresse } from '@/components/listes/adresse';
import { OngletsListe } from '@/components/listes/OngletsListe';
import { BadgeStatut, Tag } from '@/components/ui/Badge';
import { Button, ButtonLink, Mot } from '@/components/ui/Button';
import { DataTable, Pagination, type Colonne } from '@/components/ui/DataTable';
import { InputRecherche } from '@/components/ui/Field';
import { PageHeader } from '@/components/ui/PageHeader';
import { EmptyState } from '@/components/ui/States';
import { useEcritsEnAttente } from '@/lib/a-traiter';
import { heureCourte, jourCourt } from '@/lib/candidature';
import { ONGLETS_DOSSIERS, ongletDossiers, useDossiers, type CleOngletDossiers } from '@/lib/dossiers';
import { useDroits } from '@/lib/droits';
import { attenteDepuis, dateHeure, ecouleDepuis, ilYa, pluriel } from '@/lib/format';
import { SEUIL_ECRIT_MS } from '@/lib/preferences';
import { STATUT_PHASE } from '@/lib/statuts';
import type { WhitelistListItem } from '@/lib/types';

/**
 * Joueurs › Candidatures : onglets À relire · Douane · À revoir · Acceptées ·
 * Refusées · Toutes (gardés dans l'adresse), recherche côté API. « Relire la
 * suivante » ouvre le dossier que l'on a pris, sinon le plus ancien libre.
 * L'onglet À relire montre l'attente et « Prendre » ; les autres montrent la
 * phase. Une candidature de première whitelist n'a pas de clan : la ligne
 * montre le nom choisi par le candidat et son village, jamais un clan.
 */

const PAR_PAGE = 20;

/** Tableau étroit (barre dépliée sur petit écran) : la phase suffit, les étapes s'effacent. */
const ETAPES_SI_PLACE = '@container md:@max-[880px]:[&_:is(th,td):nth-child(5):not([colspan])]:hidden';

export default function DossiersPage() {
  return (
    <Garde capacites={['candidatures.relire']}>
      <Dossiers />
    </Garde>
  );
}

function Dossiers() {
  const router = useRouter();
  const { moi } = useDroits();
  const { lire, ecrire } = useAdresse();
  const onglet = ongletDossiers(lire('onglet'));
  const cle = onglet.cle;
  const [saisie, setSaisie] = useState('');
  const [q, setQ] = useState('');
  const [page, setPage] = useState(0);

  useEffect(() => {
    const t = setTimeout(() => setQ(saisie.trim()), 300);
    return () => clearTimeout(t);
  }, [saisie]);
  useEffect(() => setPage(0), [cle, q]);

  const { data, isLoading, isFetching, error, refetch } = useDossiers(onglet, q, page, PAR_PAGE);
  const compteurs = data?.compteurs;
  const items = data?.items ?? [];
  const aRelire = cle === 'ECRIT';

  // Même requête que le compteur du menu : le dossier à ouvrir d'un clic.
  const file = useEcritsEnAttente(true).data?.items ?? [];
  const suivante = file.find((w) => moi && w.assignee?.id === moi.id) ?? file.find((w) => !w.assignee);
  const ouvrir = (w: WhitelistListItem) => router.push(`/whitelist/${w.id}?onglet=${cle}`);

  const envoi: Colonne<WhitelistListItem> = {
    cle: 'envoi',
    titre: aRelire ? 'Attente' : 'Envoyée',
    serre: true,
    align: aRelire ? 'droite' : undefined,
    rendu: (w) => {
      const enRetard = w.phase === 'ECRIT_EN_ATTENTE' && ecouleDepuis(w.submittedAt) > SEUIL_ECRIT_MS;
      return (
        <span className={`tabular ${enRetard ? 'late' : ''}`} title={`Envoyée le ${dateHeure(w.submittedAt)}`}>
          {aRelire ? attenteDepuis(w.submittedAt) : ilYa(w.submittedAt)}
        </span>
      );
    },
  };

  const colonnes: Colonne<WhitelistListItem>[] = [
    {
      cle: 'perso',
      titre: 'Personnage',
      principal: true,
      souple: true,
      rendu: (w) => (
        <span className="two block min-w-0">
          <span className="block truncate">{`${w.firstName} ${w.lastName}`.trim()}</span>
          <span className="sub2 truncate font-normal">
            {w.village}
            {w.renvoi && aRelire && ' · corrigée'}
            {w.formVersion < 2 && (
              <>
                {' · '}
                <Tag title="Envoyée avec l’ancien launcher">ancien formulaire</Tag>
              </>
            )}
          </span>
        </span>
      ),
    },
    {
      cle: 'joueur',
      titre: 'Joueur',
      serre: true,
      rendu: (w) => (
        <span className="who">
          <MCAvatar uuid={w.user.minecraftUuid} size={22} />
          <span className="truncate text-fg">{w.user.minecraftUsername}</span>
        </span>
      ),
    },
    ...(aRelire
      ? []
      : [
          {
            cle: 'phase',
            titre: 'Phase',
            serre: true,
            rendu: (w: WhitelistListItem) => (
              <span className="two flex flex-col items-start gap-1 max-md:flex-row max-md:items-center max-md:gap-2">
                <BadgeStatut statut={STATUT_PHASE[w.phase]} />
                {w.phase === 'DOUANE_RESERVEE' && w.reservation && (
                  <span className="sub2">
                    {jourCourt(w.reservation.convocationAt)}, {heureCourte(w.reservation.convocationAt)}
                  </span>
                )}
              </span>
            ),
          },
        ]),
    envoi,
    { cle: 'parties', titre: 'Étapes', serre: true, rendu: (w) => <TrioParties {...w} /> },
    {
      cle: 'pris',
      titre: 'Pris par',
      serre: true,
      cacherEtroit: true,
      rendu: (w) => <AssigneeBadge assignee={w.assignee} />,
    },
    ...(aRelire
      ? [
          {
            cle: 'action',
            titre: <span className="sr-only">Action</span>,
            align: 'droite' as const,
            serre: true,
            rendu: (w: WhitelistListItem) => (w.assignee ? null : <Prendre w={w} />),
          },
        ]
      : []),
  ];

  return (
    <div className="page">
      <PageHeader
        titre="Candidatures"
        sousTitre={
          compteurs ? (
            <>
              <b>{pluriel(compteurs.ECRIT, 'candidature')} à relire</b>
              {file[0] && ` · plus ancienne : ${attenteDepuis(file[0].submittedAt)}`}
              {` · ${pluriel(compteurs.DOUANE, 'candidat')} à la douane`}
            </>
          ) : (
            'Relecture, douane, décisions'
          )
        }
        actions={
          suivante && (
            <ButtonLink href={`/whitelist/${suivante.id}?onglet=ECRIT`} variante="primary" icone="scroll-text">
              Relire la suivante
            </ButtonLink>
          )
        }
      />

      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <OngletsListe<CleOngletDossiers>
          label="Candidatures affichées"
          valeur={cle}
          onChange={(v) => ecrire({ onglet: v === 'ECRIT' ? null : v })}
          options={ONGLETS_DOSSIERS.map((o) => ({
            valeur: o.cle,
            label: o.label,
            n: o.filtre && compteurs ? compteurs[o.filtre] : o.cle === cle && data ? data.total : null,
          }))}
        />
        <InputRecherche
          value={saisie}
          onChange={(e) => setSaisie(e.target.value)}
          placeholder="Personnage, pseudo, Discord"
          aria-label="Rechercher une candidature"
          raccourci="/"
          maxLength={64}
          conteneur="w-full md:w-88"
        />
      </div>

      <div className={aRelire ? undefined : ETAPES_SI_PLACE}>
        <DataTable<WhitelistListItem>
          label="Candidatures"
          colonnes={colonnes}
          lignes={items}
          cle={(w) => w.id}
          chargement={isLoading}
          erreur={error as Error | null}
          onReessayer={() => void refetch()}
          onOuvrir={ouvrir}
          vide={
            <EmptyState
              icone="scroll-text"
              titre={
                q
                  ? `Aucune candidature pour « ${q} ».`
                  : aRelire
                    ? 'Tout est relu.'
                    : 'Aucune candidature dans cet onglet.'
              }
              aide={!q && aRelire ? 'Les nouvelles candidatures arrivent ici dès leur envoi depuis le launcher.' : undefined}
              action={q ? <Button onClick={() => setSaisie('')}>Effacer la recherche</Button> : undefined}
            />
          }
          pied={
            data && data.total > 0 ? (
              <>
                <Pagination page={page} total={data.total} parPage={PAR_PAGE} onPage={setPage} occupe={isFetching} />
                <LegendeSymboles />
              </>
            ) : undefined
          }
        />
      </div>
    </div>
  );
}

/** Fin de ligne de l'onglet À relire : prendre une candidature libre. */
function Prendre({ w }: { w: WhitelistListItem }) {
  const { prendre } = usePrise('whitelist', w.id);
  const nom = `${w.firstName} ${w.lastName}`.trim();
  return (
    <Mot enCours={prendre.isPending} onClick={() => prendre.mutate(false)} aria-label={`Prendre : ${nom}`}>
      Prendre
    </Mot>
  );
}
