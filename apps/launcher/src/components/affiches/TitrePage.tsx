import { useEffect, type ReactNode } from "react";
import { cn } from "../../lib/cn";
import { garderAdresse } from "../../lib/images-gardees";
import { PIEDS, type NomPied } from "./images";

/** Décor sombre fixé en bas de la fenêtre, derrière une page de travail. */
export function PiedDecor({ decor }: { decor: NomPied }) {
  useEffect(() => garderAdresse(PIEDS[decor]), [decor]);
  return <div aria-hidden className="af-pied" style={{ backgroundImage: `url("${PIEDS[decor]}")` }} />;
}

/** Titre simple d'une page de travail ; `droite` accueille une recherche ou un bouton. */
export function TitrePage({ children, droite }: { children: ReactNode; droite?: ReactNode }) {
  return (
    <header className="af-titre">
      <h1 data-titre-page tabIndex={-1}>
        {children}
      </h1>
      {droite}
    </header>
  );
}

type Props = {
  titre: ReactNode;
  /** Décor du bas de page : l'arène, la Tour de l'Hokage ou la Grande Porte. */
  pied?: NomPied;
  droite?: ReactNode;
  className?: string;
  children: ReactNode;
};

/** Page de travail complète : marges, titre simple et décor de pied de page. */
export function PageTravail({ titre, pied, droite, className, children }: Props) {
  return (
    <div className={cn("af-travail", className)}>
      {pied && <PiedDecor decor={pied} />}
      <TitrePage droite={droite}>{titre}</TitrePage>
      {children}
    </div>
  );
}
