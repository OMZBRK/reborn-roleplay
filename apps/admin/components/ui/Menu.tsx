'use client';

import { useEffect, useId, useLayoutEffect, useRef, useState, type CSSProperties, type ReactNode } from 'react';
import { Icone, type NomIcone } from './Icone';
import { Kbd } from './Kbd';

export interface EntreeMenu {
  cle: string;
  label: ReactNode;
  icone?: NomIcone;
  /** Touche affichée à droite (« ? »). */
  raccourci?: string;
  /** Sans objet au doigt (l'aide du clavier) : masquée sur téléphone. */
  clavier?: boolean;
  danger?: boolean;
  onClick: () => void;
}

/**
 * Menu déroulant : un bouton et sa liste d'entrées. Échap ou un clic dehors
 * le referme, flèches pour passer d'une entrée à l'autre. La liste est en
 * position fixe, calée sur le bouton (au-dessus s'il manque de place) : un
 * tableau qui défile ne la coupe pas.
 */
export function Menu({
  label,
  className,
  entrees,
  entete,
  children,
}: {
  /** Nom du bouton pour les lecteurs d'écran, et info-bulle. */
  label: string;
  /** Classes du bouton. */
  className: string;
  entrees: EntreeMenu[];
  /** Bloc au-dessus des entrées (menu du compte). */
  entete?: ReactNode;
  children: ReactNode;
}) {
  const [place, setPlace] = useState<CSSProperties | null>(null);
  const racine = useRef<HTMLDivElement>(null);
  const bouton = useRef<HTMLButtonElement>(null);
  const liste = useRef<HTMLDivElement>(null);
  const id = useId();
  const ouvert = place !== null;

  function basculer() {
    if (ouvert) {
      setPlace(null);
      return;
    }
    const r = bouton.current!.getBoundingClientRect();
    const versLeHaut = window.innerHeight - r.bottom < 48 + entrees.length * 44 && r.top > window.innerHeight / 2;
    setPlace({
      right: Math.max(12, document.documentElement.clientWidth - r.right),
      ...(versLeHaut ? { bottom: window.innerHeight - r.top + 6 } : { top: r.bottom + 6 }),
    });
  }

  // Bouton à gauche d'un écran étroit : la liste sortirait de l'écran, elle se cale au bord.
  useLayoutEffect(() => {
    if (ouvert && liste.current!.getBoundingClientRect().left < 12)
      setPlace((p) => p && { ...p, right: undefined, left: 12 });
  }, [ouvert]);

  useEffect(() => {
    if (!ouvert) return;
    const items = () =>
      Array.from(racine.current?.querySelectorAll<HTMLButtonElement>('[role="menuitem"]') ?? []);
    items()[0]?.focus({ preventScroll: true });
    const fermer = () => setPlace(null);
    function dehors(e: MouseEvent) {
      if (!racine.current?.contains(e.target as Node)) fermer();
    }
    function touche(e: KeyboardEvent) {
      if (e.key === 'Escape') {
        e.stopPropagation();
        fermer();
        bouton.current?.focus();
      } else if (e.key === 'Tab') {
        fermer();
      } else if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
        e.preventDefault();
        const l = items();
        const n = l.indexOf(document.activeElement as HTMLButtonElement) + (e.key === 'ArrowDown' ? 1 : -1);
        l[(n + l.length) % l.length]?.focus();
      }
    }
    document.addEventListener('mousedown', dehors);
    document.addEventListener('keydown', touche);
    window.addEventListener('resize', fermer);
    window.addEventListener('scroll', fermer, true);
    return () => {
      document.removeEventListener('mousedown', dehors);
      document.removeEventListener('keydown', touche);
      window.removeEventListener('resize', fermer);
      window.removeEventListener('scroll', fermer, true);
    };
  }, [ouvert]);

  return (
    <div className="relative" ref={racine}>
      <button
        ref={bouton}
        type="button"
        className={className}
        aria-label={label}
        title={label}
        aria-haspopup="menu"
        aria-expanded={ouvert}
        aria-controls={ouvert ? id : undefined}
        onClick={basculer}
      >
        {children}
      </button>
      {ouvert && (
        <div ref={liste} className="pop menu-pop" style={place}>
          {entete && <div className="menu-tete">{entete}</div>}
          <div id={id} role="menu" aria-label={label}>
            {entrees.map((e) => (
              <button
                key={e.cle}
                type="button"
                role="menuitem"
                className={`menu-item ${e.danger ? 'danger' : ''} ${e.clavier ? 'clavier' : ''}`}
                onClick={() => {
                  setPlace(null);
                  e.onClick();
                }}
              >
                {e.icone && <Icone nom={e.icone} taille={16} />}
                {e.label}
                {e.raccourci && <Kbd>{e.raccourci}</Kbd>}
              </button>
            ))}
          </div>
        </div>
      )}
    </div>
  );
}

/** Menu « Plus » (⋯) : gestes rares ou à risque, rangés hors de la vue (remise à zéro…). */
export function MenuPlus({
  label = 'Plus d’actions',
  entrees,
  discret = false,
}: {
  label?: string;
  /** Dans une ligne de tableau : bouton sans bordure. */
  discret?: boolean;
  entrees: EntreeMenu[];
}) {
  if (entrees.length === 0) return null;
  return (
    <Menu label={label} className={`btn btn-icon ${discret ? 'btn-ghost' : ''}`} entrees={entrees}>
      <Icone nom="ellipsis" taille={16} />
    </Menu>
  );
}
