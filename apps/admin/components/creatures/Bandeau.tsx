'use client';

import type { ReactNode } from 'react';
import { duree, nombre } from '@/lib/format';
import styles from './creatures.module.css';
import type { Detail, EtatFaune } from './types';

/** « 8 s », « 4 min ». */
export const dureeCourte = (ms: number) => (ms < 60_000 ? `${Math.max(0, Math.floor(ms / 1_000))} s` : duree(ms));

/** « à l’instant », « il y a 12 s », « il y a 4 min ». */
function vu(etatA: number): string {
  const ms = Date.now() - etatA;
  return ms < 10_000 ? 'Vu à l’instant' : `Vu il y a ${dureeCourte(ms)}`;
}

/** L'essentiel en tête : si ça tourne, combien il y en a, et jusqu'où ça peut monter. */
export function Bandeau({
  etat,
  detail,
  etatA,
  coupe,
  attendu,
}: {
  etat: EtatFaune;
  detail: Detail | null;
  etatA: number | null;
  /** Dernier état connu, plus suivi en direct : il est grisé. */
  coupe: boolean;
  /** Il date, et le neuf est en route. */
  attendu: boolean;
}) {
  const { auto, staff } = etat.presentes;
  const plafonds = detail?.regles.plafonds;
  const sansMonde = detail?.regles.mondes.length === 0;
  const plein = !!plafonds && plafonds.serveur > 0 && auto >= plafonds.serveur;
  const staffPlein = !!detail && staff >= detail.limites.staff;
  return (
    <dl className={`card ${styles.etat}`} data-coupe={coupe || undefined}>
      <Case label="Apparitions" note={attendu ? 'Mise à jour en cours' : etatA !== null && vu(etatA)}>
        <span className="badge-dot" data-ton={etat.pause ? 'attention' : sansMonde ? undefined : 'succes'} aria-hidden />
        {etat.pause ? 'En pause' : sansMonde ? 'Aucun monde choisi' : 'En marche'}
      </Case>
      <Case
        label="Apparues seules"
        note={plafonds && `sur ${nombre(plafonds.serveur)}`}
        ton={plein ? 'attention' : undefined}
      >
        {nombre(auto)}
      </Case>
      <Case
        label="Posées par le staff"
        note={detail && `sur ${nombre(detail.limites.staff)}`}
        ton={staffPlein ? 'attention' : undefined}
      >
        {nombre(staff)}
      </Case>
      <Case label="Autour d’un joueur" note="au plus">
        {plafonds ? nombre(plafonds.joueur) : '—'}
      </Case>
    </dl>
  );
}

function Case({
  label,
  note,
  ton,
  children,
}: {
  label: string;
  note?: ReactNode;
  ton?: 'attention';
  children: ReactNode;
}) {
  return (
    <div className={styles.case} data-ton={ton}>
      <dt>{label}</dt>
      <dd>
        <b>{children}</b>
        {note && <span>{note}</span>}
      </dd>
    </div>
  );
}
