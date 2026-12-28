import type { ReactNode } from "react";
import { cn } from "../../lib/cn";

type Props = {
  /** Colonne de gauche : une <ListeMots>, avec ou sans <Recherche> au-dessus. */
  liste: ReactNode;
  children: ReactNode;
  /** Longue page : sommaire étroit qui reste en haut pendant la lecture. */
  longue?: boolean;
  className?: string;
};

/** Deux colonnes : la liste à gauche, ce qu'on lit à droite. */
export function Lecture({ liste, children, longue = false, className }: Props) {
  return (
    <div className={cn("af-lecture", longue && "af-lecture--longue", className)}>
      <div className="af-lecture-liste af-defile">{liste}</div>
      <div className="min-w-0">{children}</div>
    </div>
  );
}

/** Texte à lire : titres, paragraphes, listes au tiret rouge et mots trouvés (<mark>). */
export function Texte({ children, className }: { children: ReactNode; className?: string }) {
  return <div className={cn("af-texte", className)}>{children}</div>;
}
