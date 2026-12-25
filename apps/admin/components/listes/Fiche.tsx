'use client';

import { Children, type ReactNode } from 'react';
import { ButtonLink } from '@/components/ui/Button';
import { LienRetour } from '@/components/ui/PageHeader';
import { EmptyState, ErrorState } from '@/components/ui/States';
import { ApiError } from '@/lib/api';

/** Fiche en cours de chargement : la forme de la page, avec le retour déjà utilisable. */
export function FicheEnAttente({ retour }: { retour: { href: string; label: string } }) {
  return (
    <div className="page" aria-busy="true" aria-label="Chargement">
      <LienRetour href={retour.href}>{retour.label}</LienRetour>
      <span className="sk mb-3 mt-2 block w-64" style={{ height: 22 }} />
      <span className="sk mb-6 block w-80 max-w-full" />
      <div className="split">
        <div className="card card-b flex flex-col gap-4 pt-5">
          {[60, 90, 82, 74, 88, 50].map((l) => (
            <span key={l} className="sk" style={{ width: `${l}%` }} />
          ))}
        </div>
        <div className="card card-b flex flex-col gap-4 pt-5">
          {[40, 80, 65].map((l) => (
            <span key={l} className="sk" style={{ width: `${l}%` }} />
          ))}
        </div>
      </div>
    </div>
  );
}

/** Fiche introuvable (404) ou illisible : ce qui s'est passé, et par où sortir. */
export function FicheErreur({
  retour,
  introuvable,
  erreur,
  onReessayer,
}: {
  retour: { href: string; label: string };
  /** « Ticket introuvable. » */
  introuvable: string;
  erreur: unknown;
  onReessayer: () => void;
}) {
  const absente = !erreur || (erreur instanceof ApiError && erreur.status === 404);
  return (
    <div className="page">
      <LienRetour href={retour.href}>{retour.label}</LienRetour>
      {absente ? (
        <EmptyState
          icone="search"
          titre={introuvable}
          aide="Le dossier a été supprimé, ou l’adresse est incomplète."
          action={<ButtonLink href={retour.href}>Retour à la liste</ButtonLink>}
        />
      ) : (
        <ErrorState erreur={erreur} onReessayer={onReessayer} />
      )}
    </div>
  );
}

/** Mentions à la suite, séparées par un point médian qui ne passe jamais en début de ligne. */
export function Infos({ children }: { children: ReactNode }) {
  const liste = Children.toArray(children);
  return (
    <span className="inline-flex flex-wrap items-center gap-x-1.5 gap-y-1">
      {liste.map((x, i) => (
        <span key={i} className="inline-flex min-w-0 items-center gap-1.5">
          {x}
          {i < liste.length - 1 && <span aria-hidden>·</span>}
        </span>
      ))}
    </span>
  );
}
