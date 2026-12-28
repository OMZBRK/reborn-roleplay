import { useEffect, useId, useRef, type ReactNode } from "react";
import { X } from "lucide-react";
import { cn } from "../../lib/cn";
import { BandeDeplacement } from "../system/BandeDeplacement";
import { Portal } from "../system/Portal";
import { focusables, garderTab } from "./clavier";

type Props = {
  ouverte: boolean;
  /** Absent : la fenêtre ne se ferme que par ses propres boutons (ni croix, ni Échap, ni clic à côté). */
  onFermer?: () => void;
  titre: ReactNode;
  children?: ReactNode;
  /**
   * Boutons du bas, à droite. À l'ouverture, le focus va au bouton marqué `data-premier`,
   * sinon au premier champ à remplir, sinon au premier de ces boutons : mets « Annuler »
   * d'abord devant un geste sans retour.
   */
  actions?: ReactNode;
  large?: boolean;
  /** Passe devant une visionneuse plein écran (z 90). */
  devant?: boolean;
  /** Question grave (suppression, renoncement) : annoncée comme une alerte. */
  alerte?: boolean;
  className?: string;
};

/** Fenêtre au-dessus de la page : focus gardé dedans, Échap pour fermer, focus rendu à la fermeture. */
export function Modale(props: Props) {
  return <Portal>{props.ouverte && <Cadre {...props} />}</Portal>;
}

function Cadre({ onFermer, titre, children, actions, large, devant, alerte, className }: Props) {
  const id = useId();
  const cadre = useRef<HTMLDivElement>(null);
  const fermer = useRef(onFermer);
  fermer.current = onFermer;

  useEffect(() => {
    const avant = document.activeElement as HTMLElement | null;
    const boite = cadre.current;
    if (boite && !boite.contains(document.activeElement)) {
      const tous = focusables(boite);
      const cible =
        tous.find((el) => el.matches("[data-premier]")) ??
        tous.find((el) => el.matches("input, textarea, select")) ??
        tous.find((el) => el.closest(".af-modale-actions")) ??
        boite;
      cible.focus({ preventScroll: true });
    }
    return () => {
      if (avant && document.contains(avant)) avant.focus({ preventScroll: true });
    };
  }, []);

  // Le bouton qui avait le focus a disparu (« Installer » devient une jauge) : le focus reste
  // dans la fenêtre du dessus, il ne tombe pas derrière elle.
  useEffect(() => {
    const boite = cadre.current;
    const toutes = document.querySelectorAll(".af-modale");
    if (boite && toutes[toutes.length - 1] === boite && document.activeElement === document.body) {
      boite.focus({ preventScroll: true });
    }
  });

  // Capture : la fenêtre passe avant ce qu'elle recouvre (panneau, visionneuse).
  useEffect(() => {
    const touche = (e: KeyboardEvent) => {
      if (e.key !== "Escape" || !fermer.current) return;
      // Deux fenêtres ouvertes : seule celle du dessus répond.
      const toutes = document.querySelectorAll(".af-modale");
      if (toutes[toutes.length - 1] !== cadre.current) return;
      e.preventDefault();
      e.stopPropagation();
      fermer.current();
    };
    window.addEventListener("keydown", touche, true);
    return () => window.removeEventListener("keydown", touche, true);
  }, []);

  return (
    <div
      className={cn("af-fond", devant && "af-fond--devant")}
      onMouseDown={(e) => {
        if (e.target === e.currentTarget) onFermer?.();
      }}
    >
      <BandeDeplacement />
      <div
        ref={cadre}
        role={alerte ? "alertdialog" : "dialog"}
        aria-modal="true"
        aria-labelledby={`${id}t`}
        aria-describedby={alerte ? `${id}c` : undefined}
        tabIndex={-1}
        className={cn("af-modale", large && "af-modale--large", className)}
        onKeyDown={garderTab}
      >
        <h2 id={`${id}t`} className="af-modale-titre">
          {titre}
        </h2>
        {children && (
          <div id={`${id}c`} className="af-modale-corps af-defile">
            {children}
          </div>
        )}
        {actions && <div className="af-modale-actions">{actions}</div>}
        {onFermer && (
          <button type="button" className="af-fermer" aria-label="Fermer" onClick={onFermer}>
            <X aria-hidden />
          </button>
        )}
      </div>
    </div>
  );
}

/** Avis bref en bas de l'écran (« Réglage enregistré ») ; la page choisit quand il s'en va. */
export function Avis({ children }: { children: ReactNode }) {
  return (
    <Portal>
      <div role="status" className="af-avis">
        {children}
      </div>
    </Portal>
  );
}
