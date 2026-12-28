import type { ButtonHTMLAttributes, ComponentType, ReactNode, Ref } from "react";
import { Link } from "react-router";
import { Loader2 } from "lucide-react";
import { cn } from "../../lib/cn";

export type VarianteBouton = "principal" | "petit" | "second" | "lien";

type Commun = {
  /** principal : le grand bouton laqué, un seul par écran. petit : le même en 48 px. second : contour crème. lien : mot souligné. */
  variante?: VarianteBouton;
  /** Pictogramme lucide, avant le mot. */
  icone?: ComponentType<{ className?: string }>;
  /** Travail en cours : roue à la place du pictogramme, bouton éteint. */
  occupe?: boolean;
  /** Éteint la couleur sans désactiver (principal et petit). */
  calme?: boolean;
  className?: string;
  children: ReactNode;
};

type Props = Commun &
  Omit<ButtonHTMLAttributes<HTMLButtonElement>, "className" | "children"> & {
    /** Adresse du launcher : le bouton devient un lien de navigation. */
    to?: string;
    ref?: Ref<HTMLButtonElement>;
  };

export function classeBouton(variante: VarianteBouton, calme = false): string {
  if (variante === "second") return "af-second";
  if (variante === "lien") return "af-lien";
  return cn("af-principal", variante === "petit" && "af-principal--petit", calme && "af-principal--calme");
}

/** Tous les boutons du style : principal, petit, second et lien. */
export function Bouton({ variante = "second", icone: Icone, occupe = false, calme = false, to, className, children, disabled, ref, ...reste }: Props) {
  const classes = cn(classeBouton(variante, calme), className);
  const dedans = (
    <>
      {occupe ? <Loader2 className="animate-spin" aria-hidden /> : Icone && <Icone aria-hidden />}
      {children}
    </>
  );
  if (to && !disabled && !occupe) {
    return (
      <Link to={to} className={classes} title={reste.title} aria-label={reste["aria-label"]}>
        {dedans}
      </Link>
    );
  }
  return (
    <button ref={ref} type="button" className={classes} disabled={disabled || occupe} aria-busy={occupe || undefined} {...reste}>
      {dedans}
    </button>
  );
}

/** L'état affiché à la place du bouton principal (« En jeu », « Serveur fermé ») : lu par les lecteurs d'écran, pas cliquable. */
export function EtatPrincipal({ children, className }: { children: ReactNode; className?: string }) {
  return (
    <div role="status" className={cn("af-principal af-principal--calme", className)}>
      {children}
    </div>
  );
}
