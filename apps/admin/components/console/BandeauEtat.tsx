'use client';

import type { ReactNode } from 'react';
import { duree, nombre } from '@/lib/format';
import styles from './console.module.css';
import type { Presence } from './types';

const UN_CHIFFRE = new Intl.NumberFormat('fr-FR', { minimumFractionDigits: 1, maximumFractionDigits: 1 });
const giga = (mo: number) => new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 1 }).format(mo / 1024);

type Ton = 'succes' | 'attention' | 'danger';

/** 20 = parfait. Sous 19 les joueurs commencent à le sentir, sous 15 tout le monde. */
export function fluidite(tps: number): { ton: Ton; label: string } {
  if (tps >= 19) return { ton: 'succes', label: 'Fluide' };
  if (tps >= 15) return { ton: 'attention', label: 'Ralenti' };
  return { ton: 'danger', label: 'Très lent' };
}

/** « à l’instant », « il y a 8 s », « il y a 4 min ». */
function signe(p: Presence): string {
  if (p.derniereNouvelle === null) return 'Jamais vu';
  const ms = Math.max(0, Date.now() - p.derniereNouvelle);
  // En ligne = moins de 15 s pour l'API : l'horloge du navigateur n'y change rien.
  const s = Math.floor((p.enLigne ? Math.min(ms, 14_000) : ms) / 1_000);
  if (s < 5) return 'Vu à l’instant';
  return s < 60 ? `Vu il y a ${s} s` : `Vu il y a ${duree(ms)}`;
}

/**
 * L'essentiel du serveur, en tête : en ligne ou non, joueurs, TPS, mémoire.
 * `coupe` : le panel n'a plus de réponse, on n'affirme plus rien.
 */
export function BandeauEtat({ presence, coupe }: { presence: Presence; coupe: boolean }) {
  const { enLigne, etat } = presence;
  const actuel = enLigne && !coupe ? etat : null;
  const tps = actuel?.tps ?? null;
  const f = tps === null ? null : fluidite(tps);
  const memoire = actuel?.memoireMo ?? null;
  const memoireMax = actuel?.memoireMaxMo ?? null;
  const part = memoire !== null && memoireMax ? Math.min(1, memoire / memoireMax) : null;

  return (
    <dl className={`card ${styles.etat}`}>
      <Case label="État" note={coupe ? null : signe(presence)}>
        <span className="badge-dot" data-ton={coupe ? undefined : enLigne ? 'succes' : 'danger'} aria-hidden />
        {coupe ? 'Inconnu' : enLigne ? 'En ligne' : 'Hors ligne'}
      </Case>
      <Case label="Joueurs" note={actuel?.joueursMax != null ? `sur ${nombre(actuel.joueursMax)}` : null}>
        {actuel?.joueurs != null ? nombre(actuel.joueurs) : '—'}
      </Case>
      <Case
        label="TPS"
        note={f?.label}
        ton={f?.ton}
        title={actuel?.mspt != null ? `${UN_CHIFFRE.format(actuel.mspt)} ms par tick` : undefined}
      >
        {tps !== null ? UN_CHIFFRE.format(Math.min(tps, 20)) : '—'}
      </Case>
      <Case
        label="Mémoire"
        note={memoireMax ? `sur ${giga(memoireMax)} Go` : null}
        ton={part !== null && part >= 0.9 ? 'attention' : undefined}
      >
        {memoire !== null ? `${giga(memoire)} Go` : '—'}
        {part !== null && (
          <span className={`fb ${styles.jauge}`} aria-hidden>
            <i style={{ width: `${part * 100}%` }} />
          </span>
        )}
      </Case>
    </dl>
  );
}

function Case({
  label,
  note,
  ton,
  title,
  children,
}: {
  label: string;
  note?: ReactNode;
  ton?: Ton;
  title?: string;
  children: ReactNode;
}) {
  return (
    <div className={styles.case} title={title} data-ton={ton}>
      <dt>{label}</dt>
      <dd>
        <b>{children}</b>
        {note && <span>{note}</span>}
      </dd>
    </div>
  );
}
