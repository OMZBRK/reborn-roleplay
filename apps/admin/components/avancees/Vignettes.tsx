'use client';

import { useState } from 'react';
import { Icone } from '@/components/ui/Icone';
import { RECENTES, iconeDe, type Membre, type Realisation } from './types';

export type Ouvrir = (r: Realisation, membre: Membre) => void;

/** La miniature ; sans elle, ou si elle ne se charge pas, le genre du fichier. */
export function Miniature({ r, className }: { r: Realisation; className: string }) {
  const [ratee, setRatee] = useState<string | null>(null);
  return r.miniature && r.miniature !== ratee ? (
    // eslint-disable-next-line @next/next/no-img-element
    <img src={r.miniature} alt="" loading="lazy" onError={() => setRatee(r.miniature)} className={className} />
  ) : (
    <span className={`flex items-center justify-center text-fg-3 ${className}`}>
      <Icone nom={iconeDe(r)} taille={22} />
    </span>
  );
}

export function Vignette({ r, onClick }: { r: Realisation; onClick: () => void }) {
  return (
    <button
      type="button"
      title={r.titre}
      aria-label={`Ouvrir « ${r.titre} »`}
      onClick={onClick}
      className="block w-full overflow-hidden rounded-[6px] border border-border bg-surface-3 hover:border-fg-3"
    >
      <Miniature r={r} className="aspect-[4/3] w-full object-cover" />
    </button>
  );
}

/** Les dernières réalisations d'un membre ; « Tout voir » quand il en a d'autres. */
export function Vignettes({
  membre,
  onOuvrir,
  onTout,
}: {
  membre: Membre;
  onOuvrir: Ouvrir;
  onTout: (m: Membre) => void;
}) {
  return (
    <>
      <ul className="grid grid-cols-4 gap-2" aria-label={`Réalisations, ${membre.pseudo}`}>
        {membre.realisations.slice(0, RECENTES).map((r) => (
          <li key={r.id}>
            <Vignette r={r} onClick={() => onOuvrir(r, membre)} />
          </li>
        ))}
      </ul>
      {membre.realisations.length > RECENTES && (
        <button
          type="button"
          className="cible lien-discret self-start text-[13px] text-gold"
          aria-label={`Tout voir, ${membre.pseudo}`}
          onClick={() => onTout(membre)}
        >
          Tout voir
        </button>
      )}
    </>
  );
}
