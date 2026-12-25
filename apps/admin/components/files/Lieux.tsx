'use client';

import type { ReactNode } from 'react';
import { Dessin } from '@/components/contenu/Dessin';
import { Icone } from '@/components/ui/Icone';
import type { FileScope } from '@/lib/types';
import { nommer, type Epingle } from './outils';
import s from './files.module.css';

/** Dossiers ouverts au grade, puis l'accès rapide. En colonne à partir de 1 024 px, en puces dessous. */
export function Lieux({
  racines,
  active,
  epingles,
  ouvert,
  onOuvrir,
  onDetacher,
}: {
  racines: FileScope[];
  active: string | undefined;
  epingles: Epingle[];
  /** Fichier ou dossier affiché. */
  ouvert: string;
  onOuvrir: (e: { path: string; type: 'dir' | 'file' }) => void;
  onDetacher: (e: Epingle) => void;
}) {
  const estEpingle = epingles.some((e) => e.path === ouvert);
  return (
    <nav className={s.lieux} aria-label="Dossiers">
      <h2>Dossiers</h2>
      {racines.map((r) => {
        const { nom, detail } = nommer(r, racines);
        return (
          <Lieu
            key={r.path}
            actif={r.path === active && !estEpingle}
            titre={r.lecture ? `${r.label} (lecture seule)` : r.label}
            icone={<Icone nom="folder" taille={16} />}
            onClick={() => onOuvrir({ path: r.path, type: 'dir' })}
          >
            {nom}
            {(detail || r.lecture) && (
              <small>{[detail, r.lecture && 'Lecture seule'].filter(Boolean).join(' · ')}</small>
            )}
          </Lieu>
        );
      })}
      {epingles.length > 0 && <h2>Accès rapide</h2>}
      {epingles.map((e) => (
        <Lieu
          key={e.path}
          actif={e.path === ouvert}
          titre={e.path}
          icone={e.type === 'dir' ? <Icone nom="folder" taille={16} /> : <Dessin nom="fichier" />}
          onClick={() => onOuvrir(e)}
          fin={
            <button
              type="button"
              className={s.detacher}
              aria-label={`Retirer ${e.name} de l’accès rapide`}
              title="Retirer de l’accès rapide"
              onClick={() => onDetacher(e)}
            >
              <Icone nom="x" taille={14} />
            </button>
          }
        >
          {e.name}
        </Lieu>
      ))}
    </nav>
  );
}

function Lieu({
  actif,
  titre,
  icone,
  onClick,
  children,
  fin,
}: {
  actif: boolean;
  titre: string;
  icone: ReactNode;
  onClick: () => void;
  children: ReactNode;
  fin?: ReactNode;
}) {
  return (
    <div className={s.lieu} data-actif={actif || undefined}>
      <button type="button" title={titre} aria-current={actif || undefined} onClick={onClick}>
        {icone}
        <span className="min-w-0 truncate">{children}</span>
      </button>
      {fin}
    </div>
  );
}
