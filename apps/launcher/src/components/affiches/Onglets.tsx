import { useRef, type ComponentType, type KeyboardEvent, type ReactNode } from "react";
import { cn } from "../../lib/cn";
import { indexSuivant } from "./clavier";

export type Onglet<T extends string> = {
  id: T;
  label: string;
  icone?: ComponentType<{ className?: string }>;
  /** Nombre affiché après le mot (rien si 0). */
  compte?: number;
  /** Complément lu par les lecteurs d'écran (« réservé aux joueurs acceptés »). */
  precision?: string;
};

type Props<T extends string> = {
  /** Préfixe des identifiants : le panneau porte `${base}-panneau` (voir PanneauOnglet). */
  base: string;
  /** Ce que rangent les onglets, pour les lecteurs d'écran. */
  etiquette: string;
  onglets: readonly Onglet<T>[];
  /** `null` : aucun onglet choisi (une recherche couvre toute la page). */
  actif: T | null;
  onChange: (id: T) => void;
  /** À droite de la barre : une recherche, un bouton. */
  droite?: ReactNode;
  className?: string;
};

/** Barre d'onglets : flèches, Début et Fin au clavier, seul l'onglet actif est dans l'ordre de Tab. */
export function Onglets<T extends string>({ base, etiquette, onglets, actif, onChange, droite, className }: Props<T>) {
  const refs = useRef<(HTMLButtonElement | null)[]>([]);
  const touche = (e: KeyboardEvent<HTMLDivElement>) => {
    const i = onglets.findIndex((o) => o.id === actif);
    const suivant = indexSuivant(e.key, Math.max(0, i), onglets.length);
    if (suivant < 0) return;
    e.preventDefault();
    onChange(onglets[suivant].id);
    refs.current[suivant]?.focus();
  };
  return (
    <div className={cn("af-onglets", className)}>
      <div className="af-onglets-liste" role="tablist" aria-label={etiquette} onKeyDown={touche}>
        {onglets.map((o, i) => (
          <button
            key={o.id}
            ref={(el) => {
              refs.current[i] = el;
            }}
            type="button"
            role="tab"
            id={`${base}-onglet-${o.id}`}
            aria-selected={o.id === actif}
            aria-controls={`${base}-panneau`}
            tabIndex={o.id === actif || (actif === null && i === 0) ? 0 : -1}
            className="af-onglet"
            onClick={() => onChange(o.id)}
          >
            {o.label}
            {o.icone && <o.icone aria-hidden />}
            {!!o.compte && <span className="af-compte">{o.compte > 99 ? "99+" : o.compte}</span>}
            {o.precision && <span className="reborn-sr-only">, {o.precision}</span>}
          </button>
        ))}
      </div>
      {droite}
    </div>
  );
}

/** Le contenu de l'onglet actif, relié à sa barre par `base`. */
export function PanneauOnglet({ base, actif, className, children }: { base: string; actif: string; className?: string; children: ReactNode }) {
  return (
    <div role="tabpanel" id={`${base}-panneau`} aria-labelledby={`${base}-onglet-${actif}`} className={className}>
      {children}
    </div>
  );
}
