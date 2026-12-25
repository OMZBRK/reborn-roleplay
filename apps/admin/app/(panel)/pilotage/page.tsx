'use client';

import { useQuery } from '@tanstack/react-query';
import type { CSSProperties, ReactNode } from 'react';
import { Garde } from '@/components/Garde';
import s from '@/components/pilotage/pilotage.module.css';
import { Badge } from '@/components/ui/Badge';
import { Card, SectionTitre } from '@/components/ui/Card';
import { PageHeader } from '@/components/ui/PageHeader';
import { StatTile } from '@/components/ui/StatTile';
import { Chargement, ErrorState } from '@/components/ui/States';
import { useEcritsEnAttente, useEtatServeur, useSeancesDuJour } from '@/lib/a-traiter';
import { api } from '@/lib/api';
import { heureCourte } from '@/lib/candidature';
import { useDroits } from '@/lib/droits';
import { attenteDepuis, nombre, pluriel } from '@/lib/format';
import type { DashboardStats } from '@/lib/types';

/**
 * Statistiques (STATISTIQUES.md) : les chiffres déjà en base. Un bloc dont la
 * collecte n'est pas en service n'est pas affiché : ni zéro inventé, ni « à
 * brancher ». Chaque bloc suit les droits du grade.
 */
const BLOCS = [
  { cle: 'maintenant', label: 'Maintenant', capacite: 'pilotage.voir' },
  { cle: 'comptes', label: 'Comptes', capacite: 'pilotage.analyses' },
  { cle: 'recrutement', label: 'Recrutement', capacite: 'pilotage.analyses' },
  { cle: 'staff', label: 'Staff', capacite: 'pilotage.voir' },
] as const;

export default function PagePilotage() {
  return (
    <Garde capacites={['pilotage.voir']}>
      <Pilotage />
    </Garde>
  );
}

function Pilotage() {
  const { peut } = useDroits();
  const {
    data: d,
    error,
    refetch,
  } = useQuery({
    queryKey: ['admin', 'dashboard'],
    queryFn: () => api<DashboardStats>('/admin/dashboard'),
    refetchInterval: 30_000,
  });
  const analyses = peut('pilotage.analyses');
  const w = d?.whitelist;

  return (
    <div className="page">
      <PageHeader titre="Statistiques" sousTitre="Mis à jour toutes les 30 secondes" />
      <nav className={`anchors ${s.ancres}`} aria-label="Blocs de la page">
        {BLOCS.filter((b) => peut(b.capacite)).map((b) => (
          <a key={b.cle} href={`#${b.cle}`}>
            {b.label}
          </a>
        ))}
      </nav>
      {error && !d && (
        <div className="mt-4">
          <ErrorState erreur={error} onReessayer={() => void refetch()} />
        </div>
      )}

      <Maintenant d={d} echec={!!error} />

      {analyses && (
        <Bloc id="comptes" titre="Comptes">
          <div className="tiles">
            <Chiffre
              label="Comptes Reborn"
              icone="users"
              valeur={d?.users?.total}
              echec={!!error}
              detail="Créés par le launcher"
            />
            <Chiffre
              label="Whitelistés"
              icone="circle-check"
              valeur={d?.users?.whitelisted}
              echec={!!error}
              detail="Staff compris"
            />
            <Chiffre
              label="Nouveaux comptes · 24 h"
              icone="user"
              valeur={d?.users?.last24h}
              echec={!!error}
            />
          </div>
        </Bloc>
      )}

      <div className={s.duo}>
        {analyses && (
          <Bloc id="recrutement" titre="Recrutement">
            <Barres
              titre="Candidatures par statut"
              echec={!!error}
              lignes={
                // Le détail n'est envoyé qu'avec pilotage.analyses, sinon null.
                w && [
                  { label: 'En cours', aide: 'Écrit ou douane', n: w.pending },
                  { label: 'À revoir', aide: 'Chez le candidat', n: w.needsRevision ?? 0 },
                  { label: 'Acceptées', n: w.approved ?? 0 },
                  { label: 'Refusées', n: w.rejected ?? 0 },
                ]
              }
            />
          </Bloc>
        )}
        <Bloc id="staff" titre="Staff">
          <Barres
            titre="Tickets par statut"
            echec={!!error}
            lignes={
              d && [
                { label: 'Ouverts', n: d.tickets.open },
                { label: 'En cours', n: d.tickets.inProgress },
                { label: 'Résolus', n: d.tickets.resolved },
                { label: 'Fermés', n: d.tickets.closed },
              ]
            }
          />
        </Bloc>
      </div>
    </div>
  );
}

const Bloc = ({ id, titre, children }: { id: string; titre: ReactNode; children: ReactNode }) => (
  <section className={s.bloc} id={id}>
    <SectionTitre>{titre}</SectionTitre>
    {children}
  </section>
);

/** Tuile d'un chiffre : il charge, il s'affiche, ou « — » si la demande a échoué. */
function Chiffre({
  valeur,
  echec,
  ...reste
}: Omit<Parameters<typeof StatTile>[0], 'valeur' | 'chargement'> & {
  valeur: number | null | undefined;
  echec: boolean;
}) {
  return (
    <StatTile
      {...reste}
      valeur={valeur == null ? '—' : nombre(valeur)}
      chargement={valeur == null && !echec}
    />
  );
}

function Maintenant({ d, echec }: { d: DashboardStats | undefined; echec: boolean }) {
  const { peut, peutUne } = useDroits();
  const relire = peut('candidatures.relire');
  const organiser = peut('douane.organiser');
  const serveur = useEtatServeur();
  const ecrits = useEcritsEnAttente(relire);
  const seances = useSeancesDuJour(organiser);
  const plusAncien = ecrits.data?.items[0]?.submittedAt;
  const duJour = seances.data ?? [];
  const enLigne = serveur.data?.online ? serveur.data.players : null;

  return (
    <Bloc
      id="maintenant"
      titre={
        <span className="inline-flex items-center gap-3">
          Maintenant
          {enLigne && <Badge ton="succes">En direct</Badge>}
        </span>
      }
    >
      <div className="tiles">
        <StatTile
          label="Joueurs en ligne"
          icone="users"
          chargement={!serveur.data && !serveur.error}
          valeur={enLigne ? nombre(enLigne.online) : '—'}
          unite={enLigne && `/ ${enLigne.max}`}
          detail={
            enLigne
              ? 'Reborn'
              : serveur.data
                ? 'Serveur hors ligne'
                : 'État du serveur indisponible'
          }
        />
        {relire ? (
          <Chiffre
            label="Candidatures à relire"
            icone="scroll-text"
            valeur={ecrits.data?.compteurs.ECRIT}
            echec={!!ecrits.error}
            detail={
              plusAncien
                ? `Plus ancienne : ${attenteDepuis(plusAncien)}`
                : ecrits.data && 'Aucune en attente'
            }
            href="/whitelist"
          />
        ) : (
          <Chiffre
            label="Candidatures en cours"
            icone="scroll-text"
            valeur={d?.whitelist.pending}
            echec={echec}
            detail="Écrit ou douane"
          />
        )}
        {organiser && (
          <StatTile
            label="Douane du jour"
            icone="landmark"
            chargement={seances.isLoading}
            valeur={
              duJour.length > 0 ? nombre(duJour.reduce((n, x) => n + x.placesPrises, 0)) : '—'
            }
            unite={duJour.length > 0 && `/ ${duJour.reduce((n, x) => n + x.capacite, 0)} places`}
            detail={
              duJour.length > 0
                ? duJour
                    .map(
                      (x) =>
                        `${heureCourte(x.startAt)} · ${pluriel(x.examinateurs.length, 'examinateur')}`,
                    )
                    .join(' · ')
                : seances.error
                  ? 'Séances indisponibles'
                  : 'Aucune séance aujourd’hui'
            }
            href="/douane"
          />
        )}
        <Chiffre
          label="Tickets ouverts"
          icone="ticket"
          valeur={d && d.tickets.open + d.tickets.inProgress}
          echec={echec}
          detail={
            d && `${pluriel(d.tickets.open, 'ouvert')}, ${nombre(d.tickets.inProgress)} en cours`
          }
          href={peutUne('tickets.traiter', 'tickets.bug') ? '/tickets' : undefined}
        />
      </div>
    </Bloc>
  );
}

/** Barres horizontales d'une seule série : le chiffre est au bout, donc ni axe ni légende. */
function Barres({
  titre,
  lignes,
  echec,
}: {
  titre: string;
  lignes: Array<{ label: string; aide?: string; n: number }> | undefined;
  echec: boolean;
}) {
  const max = Math.max(1, ...(lignes ?? []).map((l) => l.n));
  return (
    <Card titre={titre} meta="Depuis l’ouverture">
      {lignes ? (
        <ul className={s.barres}>
          {lignes.map((l) => (
            <li key={l.label} title={`${l.aide ?? l.label} : ${nombre(l.n)}`}>
              <span>{l.label}</span>
              <span>
                {l.n > 0 && (
                  <span
                    className={s.barre}
                    style={{ '--part': l.n / max } as CSSProperties}
                    aria-hidden
                  />
                )}
                <b className={l.n === 0 ? 'pl-2.5' : undefined}>{nombre(l.n)}</b>
              </span>
            </li>
          ))}
        </ul>
      ) : echec ? (
        <p className="help">Chiffres indisponibles.</p>
      ) : (
        <Chargement lignes={4} />
      )}
    </Card>
  );
}
