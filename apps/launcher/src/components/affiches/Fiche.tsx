import type { ReactNode } from "react";
import { ChevronLeft } from "lucide-react";
import { Bouton } from "./Bouton";

type Props = {
  /** Petite ligne au-dessus du titre : « Règlement, thème 1 ». */
  repere?: ReactNode;
  titre: string;
  intro?: ReactNode;
  /** Revenir aux cartes. */
  onRetour: () => void;
  /** À droite du titre : une <Recherche>. */
  droite?: ReactNode;
  children: ReactNode;
};

/** Une carte ouverte : bouton Retour, titre, phrase d'introduction, puis ce qu'on lit. */
export function Fiche({ repere, titre, intro, onRetour, droite, children }: Props) {
  return (
    <article className="af-fiche">
      <header className="af-fiche-tete">
        <Bouton icone={ChevronLeft} onClick={onRetour}>
          Retour
        </Bouton>
        <div>
          {repere && <p className="af-petit">{repere}</p>}
          <h1 data-titre-page tabIndex={-1}>
            {titre}
          </h1>
        </div>
        {droite}
      </header>
      {intro && <div className="af-fiche-intro">{intro}</div>}
      {children}
    </article>
  );
}
