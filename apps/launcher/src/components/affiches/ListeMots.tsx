import { useRef, type KeyboardEvent, type ReactNode } from "react";
import { cn } from "../../lib/cn";
import { indexSuivant } from "./clavier";

export type Mot<T extends string> = {
  id: T;
  label: ReactNode;
  /** Petite ligne sous le mot. */
  detail?: ReactNode;
};

type Props<T extends string> = {
  etiquette: string;
  mots: readonly Mot<T>[];
  actif: T | null;
  onChoisir: (id: T) => void;
  /** Mots en grand, dans la police des titres (sommaire, sections des Paramètres). */
  grande?: boolean;
  /** Relie la liste à un <PanneauOnglet> du même `base` : elle devient une barre d'onglets verticale. */
  base?: string;
  className?: string;
};

/** Liste de mots, le choisi porte le tiret rouge ; flèches haut et bas, Début et Fin. */
export function ListeMots<T extends string>({ etiquette, mots, actif, onChoisir, grande = false, base, className }: Props<T>) {
  const refs = useRef<(HTMLButtonElement | null)[]>([]);
  const onglets = base !== undefined;

  const touche = (e: KeyboardEvent<HTMLElement>) => {
    const i = refs.current.findIndex((el) => el === document.activeElement);
    const suivant = indexSuivant(e.key, Math.max(0, i), mots.length, "vertical");
    if (i < 0 || suivant < 0) return;
    e.preventDefault();
    refs.current[suivant]?.focus();
    if (onglets) onChoisir(mots[suivant].id);
  };

  const boutons = mots.map((m, i) => {
    const ici = m.id === actif;
    return (
      <button
        key={m.id}
        ref={(el) => {
          refs.current[i] = el;
        }}
        type="button"
        onClick={() => onChoisir(m.id)}
        {...(onglets
          ? {
              role: "tab",
              id: `${base}-onglet-${m.id}`,
              "aria-selected": ici,
              "aria-controls": `${base}-panneau`,
              tabIndex: ici || (actif === null && i === 0) ? 0 : -1,
            }
          : { "aria-current": ici ? ("true" as const) : undefined })}
      >
        {m.label}
        {m.detail && <small>{m.detail}</small>}
      </button>
    );
  });
  const classes = cn("af-mots", grande && "af-mots--grande", className);
  return onglets ? (
    <div role="tablist" aria-orientation="vertical" aria-label={etiquette} className={classes} onKeyDown={touche}>
      {boutons}
    </div>
  ) : (
    <nav aria-label={etiquette} className={classes} onKeyDown={touche}>
      {boutons}
    </nav>
  );
}
