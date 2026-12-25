'use client';

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import Link from 'next/link';
import { use, useMemo, useState } from 'react';
import { toast } from 'sonner';
import { Garde } from '@/components/Garde';
import { MCAvatar } from '@/components/MCAvatar';
import { FicheEnAttente, FicheErreur, Infos } from '@/components/listes/Fiche';
import { Badge, BadgeStatut, Tag } from '@/components/ui/Badge';
import { Button, Mot } from '@/components/ui/Button';
import { Card, ListeKV } from '@/components/ui/Card';
import { DataTable, type Colonne } from '@/components/ui/DataTable';
import { Dialog } from '@/components/ui/Dialog';
import { Field, Input, Textarea } from '@/components/ui/Field';
import { MenuPlus } from '@/components/ui/Menu';
import { LienRetour } from '@/components/ui/PageHeader';
import { EmptyState, messageErreur } from '@/components/ui/States';
import { Chip } from '@/components/ui/Tabs';
import { api } from '@/lib/api';
import { dateHeure, heureCourte, jourLong, nomCompte } from '@/lib/candidature';
import { useDroits } from '@/lib/droits';
import { CAPACITE_BORNES } from '@/lib/douane';
import { pluriel } from '@/lib/format';
import { STATUT_RESERVATION_DOUANE, STATUT_RESULTAT_ORAL, STATUT_SEANCE_DOUANE } from '@/lib/statuts';
import type {
  EvenementPresence,
  ExaminateurPropose,
  ReservationStaff,
  SeanceStaffDetail,
} from '@/lib/types';

/**
 * Fiche d'une séance de douane : candidats rangés par vague de convocation,
 * présence en direct (l'étape suivante est un bouton de la ligne, le reste
 * au menu), absents, retraits avec motif, réglages, clôture avec notes
 * privées, annulation avec motif transmis aux candidats.
 * Les décisions se prennent au Poste de garde en jeu ; le panel les affiche.
 * Rafraîchie toutes les 5 s pendant la séance.
 */
export default function SeanceDouanePage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = use(params);
  return (
    <Garde capacites={['douane.organiser']}>
      <Seance id={id} />
    </Garde>
  );
}

function enCoursMaintenant(s: { startAt: string; endAt: string; statut: string }) {
  const t = Date.now();
  return (
    (s.statut === 'OUVERTE' || s.statut === 'FERMEE') &&
    t >= Date.parse(s.startAt) - 30 * 60_000 &&
    t <= Date.parse(s.endAt)
  );
}

function Seance({ id }: { id: string }) {
  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['admin', 'douane', 'seance', id],
    queryFn: () => api<SeanceStaffDetail>(`/admin/douane/seances/${id}`),
    refetchInterval: (q) => (q.state.data && enCoursMaintenant(q.state.data) ? 5_000 : 10_000),
  });

  const retour = { href: '/douane', label: 'Douane' };
  if (isLoading) return <FicheEnAttente retour={retour} />;
  // Un rafraîchissement raté ne ferme pas la fiche (saisie en cours).
  if (!data) {
    return (
      <FicheErreur
        retour={retour}
        introuvable="Séance introuvable."
        erreur={error}
        onReessayer={() => void refetch()}
      />
    );
  }
  return <ContenuSeance s={data} />;
}

function useInvalider() {
  const qc = useQueryClient();
  return () => {
    qc.invalidateQueries({ queryKey: ['admin', 'douane'] });
    qc.invalidateQueries({ queryKey: ['admin', 'whitelist'] });
  };
}

function ContenuSeance({ s }: { s: SeanceStaffDetail }) {
  const { moi } = useDroits();
  const invalider = useInvalider();
  const [modifier, setModifier] = useState(false);
  const [clore, setClore] = useState(false);
  const [annuler, setAnnuler] = useState(false);
  const active = s.statut === 'OUVERTE' || s.statut === 'FERMEE';
  const direct = enCoursMaintenant(s);

  const vagues = useMemo(() => {
    const parHeure = new Map<string, ReservationStaff[]>();
    for (const v of s.vagues) parHeure.set(v, []);
    for (const r of s.reservations) {
      if (!parHeure.has(r.convocationAt)) parHeure.set(r.convocationAt, []);
      parHeure.get(r.convocationAt)!.push(r);
    }
    return [...parHeure.entries()]
      .sort(([a], [b]) => a.localeCompare(b))
      .map(([heure, reservations]) => ({ heure, reservations }));
  }, [s.vagues, s.reservations]);

  const arrives = s.reservations.filter((r) => r.presentAt && r.statut !== 'CANCELLED').length;
  const acceptes = s.reservations.filter((r) => r.resultat === 'APPROVED').length;

  const statutReservations = useMutation({
    mutationFn: (statut: 'OUVERTE' | 'FERMEE') =>
      api(`/admin/douane/seances/${s.id}`, { method: 'PATCH', body: { statut } }),
    onSuccess: (_d, statut) => {
      invalider();
      toast.success(statut === 'FERMEE' ? 'Réservations fermées' : 'Réservations rouvertes');
    },
    onError: (e) => toast.error('Échec', { description: messageErreur(e) }),
  });

  const entreesPlus = active
    ? [
        s.statut === 'OUVERTE'
          ? {
              cle: 'fermer',
              label: 'Fermer les réservations',
              icone: 'lock' as const,
              onClick: () => statutReservations.mutate('FERMEE'),
            }
          : {
              cle: 'rouvrir',
              label: 'Rouvrir les réservations',
              icone: 'rotate-ccw' as const,
              onClick: () => statutReservations.mutate('OUVERTE'),
            },
        { cle: 'modifier', label: 'Modifier la capacité et les examinateurs', icone: 'pencil' as const, onClick: () => setModifier(true) },
        { cle: 'annuler', label: 'Annuler la séance…', icone: 'x' as const, danger: true, onClick: () => setAnnuler(true) },
      ]
    : [];

  const colonnes: Colonne<ReservationStaff>[] = [
    { cle: 'candidat', titre: 'Candidat', principal: true, souple: true, rendu: (r) => <Candidat r={r} /> },
    {
      cle: 'etat',
      titre: 'État',
      serre: true,
      rendu: (r) => {
        const etat = etatPresence(r);
        return <Badge ton={etat.ton}>{etat.label}</Badge>;
      },
    },
    {
      cle: 'detail',
      titre: 'Passage',
      rendu: (r) => {
        const d = detailPresence(r);
        return (
          <span className="two block md:min-w-36">
            {d.texte}
            {d.sous && <span className="sub2">{d.sous}</span>}
          </span>
        );
      },
    },
    ...(active
      ? [
          {
            cle: 'action',
            titre: 'Action',
            align: 'droite' as const,
            serre: true,
            rendu: (r: ReservationStaff) => <ActionsReservation r={r} active={active} direct={direct} />,
          },
        ]
      : []),
  ];

  const titre = `${jourLong(s.startAt)} · ${heureCourte(s.startAt)}`;

  return (
    <div className="page">
      <header className="ph">
        <div className="min-w-0 flex-1">
          <LienRetour href="/douane">Douane</LienRetour>
          <div className="flex flex-wrap items-center gap-3">
            <h1 className="ph-title first-letter:uppercase">{titre}</h1>
            {direct ? (
              <Badge ton="succes" teinte>
                En cours
              </Badge>
            ) : (
              <BadgeStatut statut={STATUT_SEANCE_DOUANE[s.statut]} />
            )}
          </div>
          <div className="ph-sub">
            <Infos>
              <span className="tabular">
                {heureCourte(s.startAt)} – {heureCourte(s.endAt)}
              </span>
              {s.openedBy && <span>planifiée par {nomCompte(s.openedBy)}</span>}
              {active && <span>rafraîchie toutes les {direct ? '5' : '10'} s</span>}
            </Infos>
          </div>
        </div>
        <div className="ph-act">
          {active && (
            <Button
              // L'or n'arrive qu'à l'heure de clore.
              variante={Date.now() > Date.parse(s.endAt) ? 'primary' : 'secondary'}
              onClick={() => setClore(true)}
              icone="check"
            >
              Clore la séance
            </Button>
          )}
          <MenuPlus entrees={entreesPlus} />
        </div>
      </header>

      <dl className="card mb-6 grid grid-cols-3 gap-4 px-5 py-4 sm:grid-cols-5">
        <Chiffre label="Inscrits" valeur={s.placesPrises} sur={s.capacite} />
        <Chiffre label="Arrivés" valeur={arrives} />
        <Chiffre label="Passés" valeur={s.compte.DONE} />
        <Chiffre label="Acceptés" valeur={acceptes} />
        <Chiffre label="Absents" valeur={s.compte.MISSED} rouge={s.compte.MISSED > 0} />
      </dl>

      <div className="@container">
        <div className="split @max-[1020px]:!grid-cols-[minmax(0,1fr)_300px] @max-[880px]:!grid-cols-1">
          <div className="stack">
            {s.reservations.length === 0 ? (
              <EmptyState
                icone="landmark"
                titre={active ? 'Aucune réservation pour l’instant.' : 'Aucune réservation.'}
                aide={active ? 'Les candidats dont l’écrit est validé réservent depuis le launcher.' : undefined}
              />
            ) : (
              <div className={ACTIONS_AU_TITRE}>
                <DataTable<ReservationStaff>
                  label="Candidats de la séance"
                  colonnes={colonnes}
                  cle={(r) => r.id}
                  estAttenue={(r) => r.statut === 'CANCELLED' || r.statut === 'MISSED'}
                  groupes={vagues.map((v, i) => {
                    const fenetre = v.reservations[0]?.fenetre;
                    return {
                      cle: v.heure,
                      n: v.reservations.length,
                      lignes: v.reservations,
                      titre: (
                        <span className="inline-block max-md:py-2">
                          {vagues.length > 1 ? `Vague ${i + 1}` : 'Convocation'} · {heureCourte(v.heure)}
                          {fenetre && (
                            <span className="ml-2 font-normal text-fg-3 max-md:ml-0 max-md:block">
                              entrée {heureCourte(fenetre.ouvreAt)} – {heureCourte(fenetre.fermeAt)},{' '}
                              {ETAT_ENTREE_COURT[fenetre.etat]}
                            </span>
                          )}
                        </span>
                      ),
                    };
                  })}
                />
              </div>
            )}
            {active && s.reservations.length > 0 && vagues.some((v) => v.reservations.length === 0) && (
              <p className="help">
                Vagues encore vides :{' '}
                {vagues
                  .filter((v) => v.reservations.length === 0)
                  .map((v) => heureCourte(v.heure))
                  .join(' · ')}
              </p>
            )}
          </div>

          <aside className="stack">
            <Card titre="Examinateurs">
              {s.examinateurs.length === 0 ? (
                <Badge ton="attention">Aucun examinateur</Badge>
              ) : (
                <ul className="flex flex-col gap-3">
                  {s.examinateurs.map((e) => {
                    // Au bureau : un candidat appelé par cet examinateur n'est pas encore sorti.
                    const auBureau =
                      direct &&
                      s.reservations.some(
                        (r) => r.examinateur?.id === e.id && r.calledAt && !r.departAt && !r.resultat,
                      );
                    return (
                      <li key={e.id} className="flex items-center justify-between gap-3 text-[14px] text-fg">
                        <span className="flex min-w-0 items-center gap-2.5">
                          <MCAvatar uuid={e.minecraftUsername} size={24} />
                          <span className="truncate">{moi?.id === e.id ? 'Toi' : nomCompte(e)}</span>
                        </span>
                        {direct && (
                          <Badge ton={auBureau ? 'succes' : 'vide'}>{auBureau ? 'Au bureau' : 'Libre'}</Badge>
                        )}
                      </li>
                    );
                  })}
                </ul>
              )}
            </Card>

            <Card titre="La séance">
              <ListeKV
                largeur={96}
                lignes={[
                  {
                    cle: 'vagues',
                    label: s.vagues.length > 1 ? 'Vagues' : 'Convocation',
                    valeur: <span className="tabular">{s.vagues.map((v) => heureCourte(v)).join(' · ')}</span>,
                  },
                  { cle: 'capacite', label: 'Capacité', valeur: pluriel(s.capacite, 'place') },
                  s.capaciteConseillee !== null &&
                    s.capaciteConseillee !== s.capacite && {
                      cle: 'conseillee',
                      label: 'Conseillée',
                      valeur: (
                        <span title="Capacité conseillée : examinateurs × heures × 4">
                          {pluriel(s.capaciteConseillee, 'place')}
                        </span>
                      ),
                    },
                  active && {
                    cle: 'resa',
                    label: 'Réservations',
                    valeur: s.statut === 'OUVERTE' ? 'Ouvertes' : 'Fermées',
                  },
                ]}
              />
            </Card>

            {s.statut === 'TERMINEE' && (
              <Card titre="Notes de clôture" meta="Privé · pour l’équipe">
                <p className="text-[13px] text-fg-3">Close le {s.clotureeAt ? dateHeure(s.clotureeAt) : '—'}</p>
                <p className="mt-2 whitespace-pre-wrap text-[14px] text-fg-2 [overflow-wrap:anywhere]">
                  {s.notes ?? 'Aucune note.'}
                </p>
              </Card>
            )}
            {s.statut === 'ANNULEE' && (
              <Card titre="Annulation" meta="Visible des candidats">
                <p className="text-[13px] text-fg-3">Annulée le {s.annuleeAt ? dateHeure(s.annuleeAt) : '—'}</p>
                <p className="mt-2 whitespace-pre-wrap text-[14px] text-fg-2 [overflow-wrap:anywhere]">{s.motifAnnulation}</p>
              </Card>
            )}
          </aside>
        </div>
      </div>

      {active && <ModifierSeance s={s} ouvert={modifier} onFermer={() => setModifier(false)} />}
      {active && <CloreSeance s={s} ouvert={clore} onFermer={() => setClore(false)} />}
      {active && <AnnulerSeance s={s} ouvert={annuler} onFermer={() => setAnnuler(false)} />}
    </div>
  );
}

function Chiffre({ label, valeur, sur, rouge = false }: { label: string; valeur: number; sur?: number; rouge?: boolean }) {
  return (
    <div>
      <dt className="text-[13px] text-fg-3">{label}</dt>
      <dd className={`tabular mt-0.5 text-[22px] font-semibold leading-tight ${rouge ? 'text-danger-text' : 'text-fg'}`}>
        {valeur}
        {sur !== undefined && <small className="ml-1.5 text-[13px] font-normal text-fg-3">/ {sur}</small>}
      </dd>
    </div>
  );
}

// ──────────────────────────── Réservations ────────────────────────────

/** Téléphone : les deux boutons d'une ligne restent à droite du nom du candidat. */
const ACTIONS_AU_TITRE =
  'max-md:[&_tr.grp>td]:!h-auto max-md:[&_tr:has(>td.r:not(:empty))>td.m]:!basis-[calc(100%-186px)] max-md:[&_td.r]:!order-[-1] max-md:[&_td.r]:!ml-auto';

/** État de la fenêtre d'entrée, après « entrée 22 h 15–23 h, … ». */
const ETAT_ENTREE_COURT: Record<ReservationStaff['fenetre']['etat'], string> = {
  A_VENIR: 'pas encore ouverte',
  OUVERTE: 'ouverte',
  FERMEE: 'fermée',
};

function etatPresence(r: ReservationStaff): { label: string; ton: 'succes' | 'info' | 'neutre' | 'attention' | 'danger' | 'vide' } {
  if (r.resultat) {
    const s = STATUT_RESULTAT_ORAL[r.resultat];
    return { label: s.label, ton: s.ton };
  }
  if (r.statut !== 'BOOKED') {
    const s = STATUT_RESERVATION_DOUANE[r.statut];
    return { label: s.label, ton: s.ton };
  }
  if (r.departAt) return { label: 'Sorti', ton: 'neutre' };
  if (r.calledAt) return { label: 'Au bureau', ton: 'info' };
  if (r.presentAt) return { label: 'Dans le hall', ton: 'neutre' };
  if (r.fenetre.etat === 'FERMEE') return { label: 'En retard', ton: 'attention' };
  return { label: 'Attendu', ton: 'vide' };
}

function Candidat({ r }: { r: ReservationStaff }) {
  return (
    <span className="two block min-w-0">
      <Link href={`/whitelist/${r.candidature.id}`} className="lien-discret block truncate">
        {`${r.candidature.firstName} ${r.candidature.lastName}`.trim()}
      </Link>
      <span className="sub2 flex flex-wrap items-center gap-x-1.5 gap-y-1 font-normal">
        {r.candidat.minecraftUsername} · {r.candidature.village}
        {r.candidature.secondPassage && <Tag>2ᵉ passage</Tag>}
        {r.candidat.seancesManquees > 0 && (
          <Tag title="Séances manquées sur ce compte">
            {r.candidat.seancesManquees} manquée{r.candidat.seancesManquees > 1 ? 's' : ''}
          </Tag>
        )}
      </span>
    </span>
  );
}

/**
 * Présence d'un candidat : pendant la séance, l'étape suivante (marquer
 * arrivé, appeler, marquer sorti) est un bouton ; le reste est au menu.
 */
function ActionsReservation({ r, active, direct }: { r: ReservationStaff; active: boolean; direct: boolean }) {
  const invalider = useInvalider();
  const [retrait, setRetrait] = useState(false);
  const reservee = r.statut === 'BOOKED';

  const presence = useMutation({
    mutationFn: (evenement: EvenementPresence) =>
      api(`/admin/douane/reservations/${r.id}/presence`, { method: 'PATCH', body: { evenement } }),
    onSuccess: invalider,
    onError: (e) => toast.error('Présence non enregistrée', { description: messageErreur(e) }),
  });
  const absence = useMutation({
    mutationFn: () => api(`/admin/douane/reservations/${r.id}/absence`, { method: 'POST' }),
    onSuccess: () => {
      invalider();
      toast.success(`${r.candidat.minecraftUsername} : séance manquée`, {
        description: 'Le candidat peut réserver une autre séance.',
      });
    },
    onError: (e) => toast.error('Échec', { description: messageErreur(e) }),
  });

  if (!active || (!reservee && r.statut !== 'DONE')) return null;

  const etapes = [
    ...(!r.presentAt
      ? [{ cle: 'ARRIVEE' as const, mot: 'Marquer arrivé', label: 'Marquer arrivé au hall', icone: 'landmark' as const }]
      : []),
    ...(!r.calledAt
      ? [{ cle: 'APPEL' as const, mot: 'Appeler', label: 'Appeler au bureau', icone: 'megaphone' as const }]
      : []),
    ...((r.presentAt || r.calledAt) && !r.departAt
      ? [{ cle: 'DEPART' as const, mot: 'Marquer sorti', label: 'Marquer sorti de la douane', icone: 'log-out' as const }]
      : []),
  ];
  const suivante = direct && reservee ? etapes[0] : undefined;
  const occupe = presence.isPending || absence.isPending;
  const menu = [
    ...etapes
      .filter((e) => e !== suivante)
      .map((e) => ({ cle: e.cle, label: e.label, icone: e.icone, onClick: () => presence.mutate(e.cle) })),
    ...(reservee && !r.presentAt
      ? [{ cle: 'absent', label: 'Marquer absent', icone: 'circle-x' as const, onClick: () => absence.mutate() }]
      : []),
    ...(reservee
      ? [{ cle: 'retrait', label: 'Retirer de la séance…', icone: 'x' as const, danger: true, onClick: () => setRetrait(true) }]
      : []),
  ];

  if (!suivante && menu.length === 0 && !occupe) return null;

  return (
    <span className="inline-flex items-center gap-1.5">
      {suivante && (
        <Mot
          enCours={occupe}
          title={suivante.label}
          aria-label={`${r.candidat.minecraftUsername} : ${suivante.label}`}
          onClick={() => presence.mutate(suivante.cle)}
        >
          {suivante.mot}
        </Mot>
      )}
      {!suivante && occupe && <span className="spin text-fg-3" aria-label="Enregistrement" />}
      {menu.length > 0 && !occupe && (
        <MenuPlus label={`Présence de ${r.candidat.minecraftUsername}`} entrees={menu} discret />
      )}
      {retrait && <RetirerCandidat r={r} onFermer={() => setRetrait(false)} />}
    </span>
  );
}

/**
 * Le détail utile selon l'avancement : passage et durée, appel, attente dans
 * le hall, retard. Le chronologique complet reste au journal.
 */
function detailPresence(r: ReservationStaff): { texte: string; sous?: string } {
  const minutes = (a: string, b: string) => Math.max(0, Math.round((Date.parse(b) - Date.parse(a)) / 60_000));
  const par = r.examinateur ? `par ${nomCompte(r.examinateur)}` : undefined;
  if (r.statut === 'CANCELLED') {
    return r.motifAnnulation ? { texte: 'Retiré', sous: r.motifAnnulation } : { texte: 'Retiré de la séance' };
  }
  if (r.statut === 'MISSED') return { texte: 'Entrée fermée', sous: `à ${heureCourte(r.fenetre.fermeAt)}` };
  if (r.resultat && r.calledAt) {
    const fin = r.departAt ?? r.decidedAt;
    const duree = fin && `${minutes(r.calledAt, fin)} min`;
    return { texte: `Passé à ${heureCourte(r.calledAt)}`, sous: [duree, par].filter(Boolean).join(' · ') || undefined };
  }
  if (r.departAt) return { texte: `Sorti à ${heureCourte(r.departAt)}`, sous: par };
  if (r.calledAt) return { texte: `Appelé à ${heureCourte(r.calledAt)}`, sous: par };
  if (r.presentAt) {
    return {
      texte: `Arrivé à ${heureCourte(r.presentAt)}`,
      sous: `il y a ${minutes(r.presentAt, new Date().toISOString())} min`,
    };
  }
  if (r.fenetre.etat === 'FERMEE') return { texte: 'Entrée fermée', sous: `à ${heureCourte(r.fenetre.fermeAt)}` };
  if (r.fenetre.etat === 'OUVERTE') return { texte: 'Entrée ouverte', sous: `jusqu’à ${heureCourte(r.fenetre.fermeAt)}` };
  return { texte: `Convoqué à ${heureCourte(r.convocationAt)}` };
}

function RetirerCandidat({ r, onFermer }: { r: ReservationStaff; onFermer: () => void }) {
  const invalider = useInvalider();
  const [motif, setMotif] = useState('');
  const mut = useMutation({
    mutationFn: () =>
      api(`/admin/douane/reservations/${r.id}/annulation`, { method: 'POST', body: { motif: motif.trim() } }),
    onSuccess: () => {
      invalider();
      toast.success(`${r.candidat.minecraftUsername} retiré de la séance`, {
        description: 'Le candidat est prévenu avec le motif.',
      });
      onFermer();
    },
    onError: (e) => toast.error('Retrait impossible', { description: messageErreur(e) }),
  });
  const pret = motif.trim().length >= 3;
  return (
    <Dialog
      ouvert
      alerte
      onFermer={onFermer}
      titre={`Retirer ${r.candidat.minecraftUsername} de la séance ?`}
      description="Sa place est libérée ; il est prévenu dans son launcher avec le motif."
      pied={
        <>
          <Button variante="ghost" onClick={onFermer}>
            Garder
          </Button>
          <Button variante="danger-solid" disabled={!pret} enCours={mut.isPending} onClick={() => mut.mutate()}>
            Retirer de la séance
          </Button>
        </>
      }
    >
      <form
        onSubmit={(e) => {
          e.preventDefault();
          if (pret) mut.mutate();
        }}
      >
        <Field label="Motif du retrait" compteur="Visible du candidat">
          {(id) => (
            <Input
              id={id}
              data-autofocus
              value={motif}
              maxLength={500}
              onChange={(e) => setMotif(e.target.value)}
              placeholder="Ex. : comportement au hall, place libérée à sa demande…"
            />
          )}
        </Field>
      </form>
    </Dialog>
  );
}

// ──────────────────────────── Actions sur la séance ────────────────────────────

function ModifierSeance({ s, ouvert, onFermer }: { s: SeanceStaffDetail; ouvert: boolean; onFermer: () => void }) {
  const invalider = useInvalider();
  const [capacite, setCapacite] = useState(s.capacite);
  const [choisis, setChoisis] = useState<string[]>(s.examinateurs.map((e) => e.id));
  const { data: examinateurs } = useQuery({
    queryKey: ['admin', 'examinateurs'],
    queryFn: () => api<ExaminateurPropose[]>('/admin/examinateurs'),
    staleTime: 5 * 60_000,
    enabled: ouvert,
  });

  const eligibles = useMemo(() => new Set((examinateurs ?? []).map((e) => e.id)), [examinateurs]);
  // Les comptes de la séance qui ne sont plus examinateurs restent affichés pour être décochés.
  const pastilles = useMemo(() => {
    if (!examinateurs) return null;
    const anciens = s.examinateurs.filter((e) => !eligibles.has(e.id)).map((e) => ({ compte: e, eligible: false }));
    return [...examinateurs.map((e) => ({ compte: e, eligible: true })), ...anciens];
  }, [examinateurs, eligibles, s.examinateurs]);

  const initiaux = s.examinateurs.map((e) => e.id);
  const listeModifiee = choisis.length !== initiaux.length || choisis.some((x) => !initiaux.includes(x));
  const nonEligibles = examinateurs ? choisis.filter((x) => !eligibles.has(x)).length : 0;
  const bloquee = listeModifiee && nonEligibles > 0;
  const capaciteValide = capacite >= Math.max(CAPACITE_BORNES.min, s.placesPrises) && capacite <= CAPACITE_BORNES.max;

  const mut = useMutation({
    mutationFn: () =>
      api<SeanceStaffDetail>(`/admin/douane/seances/${s.id}`, {
        method: 'PATCH',
        body: listeModifiee ? { capacite, examinateurIds: choisis.filter((x) => eligibles.has(x)) } : { capacite },
      }),
    onSuccess: () => {
      invalider();
      toast.success('Séance modifiée');
      onFermer();
    },
    onError: (e) => toast.error('Séance non modifiée', { description: messageErreur(e) }),
  });

  return (
    <Dialog
      ouvert={ouvert}
      onFermer={onFermer}
      titre="Modifier la séance"
      description="L’horaire ne change plus dès qu’un candidat est convoqué : annule la séance (les candidats sont prévenus) et planifies-en une autre."
      pied={
        <>
          <Button variante="ghost" onClick={onFermer}>
            Annuler
          </Button>
          <Button variante="primary" disabled={!capaciteValide || bloquee} enCours={mut.isPending} onClick={() => mut.mutate()}>
            Enregistrer
          </Button>
        </>
      }
    >
      <Field
        label="Capacité"
        aide={s.placesPrises > 0 ? `${pluriel(s.placesPrises, 'place')} déjà prise${s.placesPrises > 1 ? 's' : ''} : pas en dessous.` : undefined}
      >
        {(id) => (
          <Input
            id={id}
            type="number"
            className="w-28"
            min={Math.max(CAPACITE_BORNES.min, s.placesPrises)}
            max={CAPACITE_BORNES.max}
            value={capacite}
            onChange={(e) => setCapacite(Math.round(Number(e.target.value) || 0))}
          />
        )}
      </Field>
      <div className="field">
        <span className="label">Examinateurs</span>
        {!pastilles ? (
          <span className="help">Chargement…</span>
        ) : (
          <div className="flex flex-wrap gap-2" role="group" aria-label="Examinateurs">
            {pastilles.map(({ compte: e, eligible }) => (
              <Chip
                key={e.id}
                actif={choisis.includes(e.id)}
                onClick={() => setChoisis((c) => (c.includes(e.id) ? c.filter((x) => x !== e.id) : [...c, e.id]))}
              >
                {nomCompte(e)}
                {!eligible && ' · n’est plus examinateur'}
              </Chip>
            ))}
          </div>
        )}
        {bloquee && <span className="error-text">Décoche les comptes qui ne sont plus examinateurs pour enregistrer la liste.</span>}
      </div>
    </Dialog>
  );
}

function CloreSeance({ s, ouvert, onFermer }: { s: SeanceStaffDetail; ouvert: boolean; onFermer: () => void }) {
  const invalider = useInvalider();
  const [notes, setNotes] = useState('');
  const restantes = s.compte.BOOKED;
  const mut = useMutation({
    mutationFn: () =>
      api<SeanceStaffDetail>(`/admin/douane/seances/${s.id}/cloture`, {
        method: 'POST',
        body: { notes: notes.trim() || undefined },
      }),
    onSuccess: () => {
      invalider();
      toast.success('Séance close');
      onFermer();
    },
    onError: (e) => toast.error('Clôture impossible', { description: messageErreur(e) }),
  });
  return (
    <Dialog
      ouvert={ouvert}
      onFermer={onFermer}
      titre="Clore la séance"
      description={
        restantes > 0
          ? `${pluriel(restantes, 'place')} encore réservée${restantes > 1 ? 's' : ''}. Les candidats arrivés ne sont pas pénalisés. Les absents sont notés manqués.`
          : 'Toutes les places sont soldées.'
      }
      pied={
        <>
          <Button variante="ghost" onClick={onFermer}>
            Annuler
          </Button>
          <Button variante="primary" enCours={mut.isPending} onClick={() => mut.mutate()}>
            Clore la séance
          </Button>
        </>
      }
    >
      <Field label="Notes de clôture" compteur="Privé · pour l’équipe">
        {(id) => (
          <Textarea
            id={id}
            data-autofocus
            rows={5}
            maxLength={4000}
            value={notes}
            onChange={(e) => setNotes(e.target.value)}
            placeholder="Ce qui s’est bien passé, ce qui a coincé, les candidats à suivre…"
          />
        )}
      </Field>
    </Dialog>
  );
}

function AnnulerSeance({ s, ouvert, onFermer }: { s: SeanceStaffDetail; ouvert: boolean; onFermer: () => void }) {
  const invalider = useInvalider();
  const { peut } = useDroits();
  const [motif, setMotif] = useState('');
  const touches = s.compte.BOOKED;
  const mut = useMutation({
    mutationFn: () =>
      api<SeanceStaffDetail>(`/admin/douane/seances/${s.id}/annulation`, {
        method: 'POST',
        body: { motif: motif.trim() },
      }),
    onSuccess: () => {
      invalider();
      toast.success('Séance annulée', {
        description: touches > 0 ? `${pluriel(touches, 'candidat')} prévenu${touches > 1 ? 's' : ''}.` : undefined,
      });
      onFermer();
    },
    onError: (e) => toast.error('Annulation impossible', { description: messageErreur(e) }),
  });
  const pret = motif.trim().length >= 3 && peut('douane.organiser');
  return (
    <Dialog
      ouvert={ouvert}
      alerte
      onFermer={onFermer}
      titre="Annuler la séance ?"
      description={
        touches > 0
          ? `${pluriel(touches, 'place')} réservée${touches > 1 ? 's' : ''} : chaque candidat est prévenu dans son launcher et peut réserver une autre séance.`
          : 'Aucune place réservée.'
      }
      pied={
        <>
          <Button variante="ghost" onClick={onFermer}>
            Garder la séance
          </Button>
          <Button variante="danger-solid" disabled={!pret} enCours={mut.isPending} onClick={() => mut.mutate()}>
            Annuler la séance
          </Button>
        </>
      }
    >
      <Field label="Motif" compteur="Visible des candidats">
        {(id) => (
          <Textarea
            id={id}
            data-autofocus
            rows={3}
            maxLength={500}
            value={motif}
            onChange={(e) => setMotif(e.target.value)}
            placeholder="Ex. : examinateurs indisponibles, séance reportée à samedi…"
          />
        )}
      </Field>
    </Dialog>
  );
}
