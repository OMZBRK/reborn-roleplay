'use client';

import Link from 'next/link';
import { useRouter, useSearchParams } from 'next/navigation';
import { useMemo, useState } from 'react';
import { usePrise } from '@/components/AssignmentBlock';
import { MCAvatar } from '@/components/MCAvatar';
import { Nouveautes } from '@/components/Nouveautes';
import { Mot } from '@/components/ui/Button';
import { DataTable, type Colonne, type GroupeLignes } from '@/components/ui/DataTable';
import { Icone } from '@/components/ui/Icone';
import { Kbd } from '@/components/ui/Kbd';
import { PageHeader } from '@/components/ui/PageHeader';
import { StatTile } from '@/components/ui/StatTile';
import { EmptyState, ErrorState } from '@/components/ui/States';
import { Chip, Segmented } from '@/components/ui/Tabs';
import {
  useEtatServeur,
  useFileATraiter,
  useProchaineSeance,
  useSeancesDuJour,
  type ElementFile,
  type TypeElement,
} from '@/lib/a-traiter';
import { heureCourte, jourLong, jourProche } from '@/lib/candidature';
import { useDroits } from '@/lib/droits';
import { attenteDepuis, dateHeure, nombre, pluriel } from '@/lib/format';
import { pagesPermises, type ClePage } from '@/lib/navigation';

/**
 * Accueil (PANEL_V3 §3) : quatre tuiles selon le grade, la file « À traiter »
 * et les raccourcis. Un grade sans file voit les raccourcis en premier, puis
 * ce que l'équipe a écrit en dernier.
 */
export default function AccueilPage() {
  const { moi, peut } = useDroits();
  const f = useFileATraiter();
  const aUneFile = f.voit.ecrits || f.voit.tickets || f.voit.alertes;
  const nbTuiles = [f.voit.ecrits, f.voit.tickets, peut('douane.organiser')].filter(Boolean).length + 1;

  return (
    <div className="page">
      <PageHeader
        titre={`Bonjour ${moi?.displayName ?? moi?.minecraftUsername ?? ''}`}
        sousTitre={<span className="inline-block first-letter:uppercase">{jourLong(new Date())}</span>}
      />
      {/* Une tuile seule répéterait la barre du haut (joueurs en ligne). */}
      {nbTuiles > 1 && <Tuiles file={f} />}
      {aUneFile && <FileATraiter file={f} />}
      <Raccourcis avecTuiles={nbTuiles > 1} />
      {!aUneFile && peut('wiki.editer') && (
        <div className="mt-8">
          <Nouveautes />
        </div>
      )}
    </div>
  );
}

type FileChargee = ReturnType<typeof useFileATraiter>;

// ──────────────────────────── Tuiles ────────────────────────────

function Tuiles({ file: f }: { file: FileChargee }) {
  const { moi, peut } = useDroits();
  const douane = peut('douane.organiser');
  const serveur = useEtatServeur();
  const prochaine = useProchaineSeance(douane);
  const duJour = useSeancesDuJour(douane).data ?? [];

  // Comme les compteurs du menu : à moi, ou pris par personne.
  const aFaire = f.elements.filter((e) => !e.assignee || e.assignee.id === moi?.id);
  const ecrits = aFaire.filter((e) => e.type === 'ecrit');
  const tickets = aFaire.filter((e) => e.type === 'ticket');
  const nonPris = tickets.filter((e) => !e.assignee).length;
  const s = prochaine.data;
  const etat = serveur.data;

  return (
    <div className="mb-8 grid grid-cols-2 gap-3 lg:auto-cols-fr lg:grid-flow-col lg:grid-cols-none lg:gap-4">
      {f.voit.ecrits && (
        <StatTile
          label="Candidatures à relire"
          icone="scroll-text"
          href="/whitelist"
          chargement={f.chargement}
          valeur={nombre(ecrits.length)}
          detail={ecrits[0] ? <Anciennete e={ecrits[0]} /> : 'Tout est relu'}
        />
      )}
      {f.voit.tickets && (
        <StatTile
          label="Tickets à traiter"
          icone="ticket"
          href="/tickets"
          chargement={f.chargement}
          valeur={nombre(tickets.length)}
          detail={nonPris > 0 ? pluriel(nonPris, 'non pris', 'non pris') : tickets.length > 0 ? 'Tous pris' : 'Tout est traité'}
        />
      )}
      <StatTile
        label="Joueurs en ligne"
        icone="users"
        href={peut('joueurs.voir') ? '/players' : '/pilotage'}
        chargement={serveur.isLoading}
        valeur={etat?.online ? nombre(etat.players.online) : '—'}
        unite={etat?.online ? `/ ${nombre(etat.players.max)}` : undefined}
        detail={etat?.online ? 'Serveur en ligne' : 'Serveur hors ligne'}
      />
      {douane && (
        <StatTile
          label="Prochaine douane"
          icone="landmark"
          // Plusieurs séances le même jour : la liste, qui les met en tête.
          href={s && duJour.length < 2 ? `/douane/${s.id}` : '/douane'}
          chargement={prochaine.isLoading}
          valeur={s ? heureCourte(s.startAt) : '—'}
          unite={s ? jourProche(s.startAt) : undefined}
          detail={
            s
              ? [
                  `${s.placesPrises} / ${s.capacite} inscrits`,
                  s.examinateurs.some((x) => x.id === moi?.id) && 'tu es examinateur',
                  duJour.length > 1 && `${duJour.length} séances aujourd’hui`,
                ]
                  .filter(Boolean)
                  .join(' · ')
              : 'Aucune séance prévue'
          }
        />
      )}
    </div>
  );
}

/** La file est triée, en retard d'abord : son premier écrit est celui qui presse. */
function Anciennete({ e }: { e: ElementFile }) {
  return (
    <span className={e.retard ? 'late' : ''} title={`Depuis le ${dateHeure(e.depuis)}`}>
      Plus ancienne : {attenteDepuis(e.depuis).replaceAll(' ', '\u00a0')}
    </span>
  );
}

// ──────────────────────────── Raccourcis ────────────────────────────

/** Pages proposées, par ordre d'intérêt : les six premières permises. */
const RACCOURCIS: readonly ClePage[] = [
  'joueurs',
  'console',
  'carte',
  'creatures',
  'fichiers',
  'annonces',
  'transferts',
  'avancees',
  'wiki',
  'idees',
  'equipe',
  'statistiques',
];

function Raccourcis({ avecTuiles }: { avecTuiles: boolean }) {
  const { capacites } = useDroits();
  const permises = pagesPermises(capacites);
  const pages = RACCOURCIS.filter((c) => c !== 'joueurs' || !avecTuiles)
    .flatMap((c) => permises.filter((p) => p.cle === c))
    .slice(0, 6);
  return (
    <section className="mt-8 first-of-type:mt-0" aria-labelledby="titre-raccourcis">
      <h2 id="titre-raccourcis" className="eyebrow mb-3">
        Raccourcis
      </h2>
      <div className="grid gap-3 sm:grid-cols-2 lg:gap-4 xl:grid-cols-3">
        {pages.map((p) => (
          <Link key={p.cle} href={p.href} className="card raccourci">
            <span className="raccourci-i">
              <Icone nom={p.icone} taille={20} />
            </span>
            <span className="min-w-0">
              <span className="block font-semibold text-fg">{p.label}</span>
              <span className="block text-[13px] text-fg-3">{p.phrase}</span>
            </span>
          </Link>
        ))}
      </div>
    </section>
  );
}

// ──────────────────────────── File « À traiter » ────────────────────────────

type Filtre = 'tout' | 'moi' | 'nonpris';

const LIBELLE_TYPE: Record<TypeElement, string> = {
  ecrit: 'Candidatures',
  ticket: 'Tickets',
  alerte: 'Alertes',
};

/**
 * Une seule file de tout ce qui attend une action du staff — écrits à relire,
 * tickets, connexions suspectes — en retard d'abord, puis du plus ancien au
 * plus récent ; « à moi » en premier.
 */
function FileATraiter({ file: f }: { file: FileChargee }) {
  const router = useRouter();
  const params = useSearchParams();
  const { peut } = useDroits();

  const filtreUrl = params.get('filtre');
  const [filtre, setFiltre] = useState<Filtre>(
    filtreUrl === 'moi' || filtreUrl === 'nonpris' ? filtreUrl : 'tout',
  );
  const [types, setTypes] = useState<TypeElement[]>([]);

  const parType = (l: ElementFile[]) =>
    types.length === 0 ? l : l.filter((e) => types.includes(e.type));

  const aMoi = parType(f.aMoi);
  const nonPris = parType(f.nonPris);
  const autres = parType(f.autres);

  const groupes: GroupeLignes<ElementFile>[] = [];
  if (filtre !== 'nonpris') {
    groupes.push({ cle: 'moi', titre: 'À moi', n: aMoi.length, lignes: aMoi });
  }
  if (filtre !== 'moi') {
    groupes.push({ cle: 'nonpris', titre: 'Non pris', n: nonPris.length, lignes: nonPris });
  }
  if (filtre === 'tout') {
    const noms = [...new Set(autres.map((e) => e.assignee?.minecraftUsername).filter(Boolean))];
    groupes.push({
      cle: 'autres',
      titre: 'Pris par d’autres',
      n: autres.length,
      lignes: autres,
      replie: true,
      resume: noms.slice(0, 4).join(', '),
    });
  }

  const totalVisible = aMoi.length + nonPris.length;
  const comptesType = useMemo(() => {
    const c: Record<TypeElement, number> = { ecrit: 0, ticket: 0, alerte: 0 };
    for (const e of [...f.aMoi, ...f.nonPris]) c[e.type]++;
    return c;
  }, [f.aMoi, f.nonPris]);
  const typesVisibles = (Object.keys(LIBELLE_TYPE) as TypeElement[]).filter(
    (t) =>
      (t === 'ecrit' && f.voit.ecrits) ||
      (t === 'ticket' && f.voit.tickets) ||
      (t === 'alerte' && f.voit.alertes),
  );

  const colonnes: Colonne<ElementFile>[] = [
    {
      cle: 'type',
      titre: 'Type',
      serre: true,
      rendu: (e) => (
        <span className="inline-flex items-center gap-2.5 text-fg-2">
          <Icone nom={e.icone} taille={16} className="text-fg-3" />
          {e.libelleType}
        </span>
      ),
    },
    {
      cle: 'sujet',
      titre: 'Sujet',
      principal: true,
      souple: true,
      rendu: (e) => (
        <span className="two block min-w-0">
          {/* La ligne reçoit déjà le focus et s'ouvre avec Entrée. */}
          <Link href={e.href} tabIndex={-1} className="block truncate font-medium text-fg lien-discret">
            {e.sujet}
          </Link>
          <span className="sub2 truncate">{e.detail}</span>
        </span>
      ),
    },
    {
      cle: 'joueur',
      titre: 'Joueur',
      rendu: (e) =>
        e.joueur ? (
          <span className="who">
            <MCAvatar uuid={e.joueur.uuid ?? e.joueur.pseudo} size={22} />
            {peut('joueurs.voir') && e.joueur.id ? (
              <Link href={`/players/${e.joueur.id}`} className="truncate text-fg lien-discret">
                {e.joueur.pseudo}
              </Link>
            ) : (
              <span className="truncate text-fg">{e.joueur.pseudo}</span>
            )}
          </span>
        ) : (
          <span className="text-fg-3">—</span>
        ),
    },
    {
      cle: 'attente',
      titre: 'Attente',
      align: 'droite',
      serre: true,
      rendu: (e) => (
        <span
          className={`tabular ${e.retard ? 'late' : ''}`}
          title={`Depuis le ${dateHeure(e.depuis)}${e.retard ? ' · au-delà du seuil de retard' : ''}`}
        >
          {attenteDepuis(e.depuis)}
        </span>
      ),
    },
    {
      cle: 'pris',
      titre: 'Pris par',
      cacherEtroit: true,
      rendu: (e) => <PrisPar element={e} />,
    },
    {
      cle: 'action',
      titre: <span className="sr-only">Action</span>,
      align: 'droite',
      serre: true,
      rendu: (e) => (e.prise && !e.assignee ? <MotPrendre element={e} /> : null),
    },
  ];

  return (
    <section aria-labelledby="titre-file">
      <div className="mb-3 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 id="titre-file" className="eyebrow">
            À traiter
          </h2>
          <p className="text-[13px] text-fg-3">
            {pluriel(totalVisible, 'élément')}
            {aMoi.length > 0 && <>, dont {nombre(aMoi.length)} à toi</>}
            {' · '}en retard d’abord, puis le plus ancien
          </p>
        </div>
        <Segmented<Filtre>
          label="Filtrer la file"
          valeur={filtre}
          onChange={setFiltre}
          options={[
            { valeur: 'tout', label: 'À faire', n: totalVisible },
            { valeur: 'moi', label: 'À moi', n: aMoi.length },
            { valeur: 'nonpris', label: 'Non pris', n: nonPris.length },
          ]}
        />
      </div>

      <div className="mb-3 flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap gap-2" role="group" aria-label="Types">
          {typesVisibles.length > 1 &&
            typesVisibles.map((t) => (
              <Chip
                key={t}
                actif={types.includes(t)}
                onClick={() =>
                  setTypes((l) => (l.includes(t) ? l.filter((x) => x !== t) : [...l, t]))
                }
                icone={t === 'ecrit' ? 'scroll-text' : t === 'ticket' ? 'ticket' : 'shield'}
                n={comptesType[t]}
              >
                {LIBELLE_TYPE[t]}
              </Chip>
            ))}
        </div>
        <div className="hints hidden md:flex">
          <Kbd>↑</Kbd>
          <Kbd>↓</Kbd> choisir · <Kbd>Entrée</Kbd> ouvrir · <Kbd>P</Kbd> prendre
        </div>
      </div>

      {f.erreur && f.elements.length > 0 && (
        <div className="mb-3">
          <ErrorState erreur={f.erreur} onReessayer={f.recharger} />
        </div>
      )}

      <DataTable<ElementFile>
        label="File des éléments à traiter"
        colonnes={colonnes}
        groupes={groupes}
        cle={(e) => e.cle}
        chargement={f.chargement}
        erreur={f.elements.length === 0 ? f.erreur : null}
        onReessayer={f.recharger}
        onOuvrir={(e) => router.push(e.href)}
        onToucheLigne={(ev, e) => {
          if (ev.key.toLowerCase() === 'p' && !ev.ctrlKey && !ev.metaKey && e.prise && !e.assignee) {
            ev.preventDefault();
            ev.currentTarget.querySelector<HTMLButtonElement>('[data-prendre]')?.click();
          }
        }}
        vide={
          <EmptyState
            titre="Rien à traiter."
            aide="Les nouvelles candidatures et les tickets arrivent ici."
          />
        }
      />
    </section>
  );
}

function PrisPar({ element: e }: { element: ElementFile }) {
  const { moi } = useDroits();
  if (!e.assignee) return <span className="text-fg-3">—</span>;
  return (
    <span className="who text-fg-2">
      {/* Visage tiré de l'UUID Minecraft, jamais du pseudo Discord. */}
      <MCAvatar uuid={e.assignee.minecraftUuid} size={22} />
      {moi && e.assignee.id === moi.id ? 'Toi' : e.assignee.minecraftUsername}
    </span>
  );
}

function MotPrendre({ element: e }: { element: ElementFile }) {
  const { prendre } = usePrise(e.prise!.genre, e.prise!.id, {
    statutTicket: e.prise!.statutTicket,
  });
  return (
    <Mot
      data-prendre
      enCours={prendre.isPending}
      onClick={() => prendre.mutate(false)}
      aria-label={`Prendre : ${e.sujet}`}
      title="Prendre · P"
    >
      Prendre
    </Mot>
  );
}
