import { useEffect, useRef, type ComponentType, type KeyboardEvent, type ReactNode, type RefObject } from "react";
import { NavLink } from "react-router";
import { cn } from "../../lib/cn";
import { focusables, indexSuivant, useFermeture } from "./clavier";

type Props = {
  ouvert: boolean;
  onFermer: () => void;
  /** Le bouton qui l'ouvre : le focus y revient avec Échap. */
  declencheur: RefObject<HTMLElement | null>;
  etiquette: string;
  /** Identifiant, pour `aria-controls` sur le bouton. */
  id?: string;
  /** Place et largeur : le panneau est en absolu dans son parent. */
  className?: string;
  children: ReactNode;
};

/** Petit menu flottant : flèches haut et bas, Échap et clic à côté pour fermer. */
export function Panneau({ ouvert, onFermer, declencheur, etiquette, id, className, children }: Props) {
  const bloc = useRef<HTMLDivElement>(null);
  useFermeture(ouvert, onFermer, bloc, declencheur);

  // Ouvert au clavier : le focus entre dans le menu. À la souris, il reste sur le bouton.
  useEffect(() => {
    if (ouvert && bloc.current && declencheur.current?.matches(":focus-visible")) focusables(bloc.current)[0]?.focus();
  }, [ouvert, declencheur]);

  if (!ouvert) return null;
  const touche = (e: KeyboardEvent<HTMLDivElement>) => {
    const liste = focusables(e.currentTarget);
    const suivant = indexSuivant(e.key, liste.indexOf(document.activeElement as HTMLElement), liste.length, "vertical");
    if (suivant < 0) return;
    e.preventDefault();
    liste[suivant].focus();
  };
  return (
    <div ref={bloc} id={id} role="group" aria-label={etiquette} className={cn("af-panneau", className)} onKeyDown={touche}>
      {children}
    </div>
  );
}

type PropsLigne = {
  icone?: ComponentType<{ className?: string }>;
  /** Adresse du launcher ; sinon `onClick` ; sans les deux, une simple ligne de texte. */
  to?: string;
  onClick?: () => void;
  detail?: ReactNode;
  disabled?: boolean;
  children: ReactNode;
};

/** Une ligne d'un <Panneau> : lien, action ou texte. */
export function LignePanneau({ icone: Icone, to, onClick, detail, disabled, children }: PropsLigne) {
  const dedans = (
    <>
      {Icone && <Icone aria-hidden />}
      <span>
        {children}
        {detail && <small>{detail}</small>}
      </span>
    </>
  );
  if (to) {
    return (
      <NavLink to={to} onClick={onClick} className="af-panneau-ligne">
        {dedans}
      </NavLink>
    );
  }
  if (onClick) {
    return (
      <button type="button" disabled={disabled} onClick={onClick} className="af-panneau-ligne">
        {dedans}
      </button>
    );
  }
  return <div className="af-panneau-ligne">{dedans}</div>;
}
