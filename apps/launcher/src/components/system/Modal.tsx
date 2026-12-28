import { useEffect, useRef, type ReactNode } from "react";
import { X } from "lucide-react";
import { cn } from "../../lib/cn";
import { garderTab } from "../affiches/clavier";
import { BandeDeplacement } from "./BandeDeplacement";
import { Portal } from "./Portal";

export type ModalVariant = "info" | "warning" | "danger";
export type ModalSize = "sm" | "md";

type Props = {
  open: boolean;
  /**
   * Si fourni : modale dismissable (croix top-right + ESC + click-outside).
   * Sinon : bloquante (l'utilisateur doit interagir avec le contenu pour
   * fermer — utile pour downloading/installing d'une update ou un crash
   * critique qui doit etre acquitte explicitement).
   */
  onClose?: () => void;
  variant?: ModalVariant;
  /** "sm" = 340px (UpdateModal style Reborn), "md" = 420px (default). */
  size?: ModalSize;
  /** Passe devant les voiles plein écran (visionneuse de captures, z 90). */
  onTop?: boolean;
  children: ReactNode;
};

// Cadre nu, sans titre ni boutons : pour les fenêtres qui composent tout leur contenu
// (bouton Jouer, douane, suivi). Une nouvelle fenêtre prend plutôt <Modale>
// (components/affiches), qui pose titre, texte et boutons au bon endroit.
export function Modal({ open, onClose, variant = "info", size = "md", onTop = false, children }: Props) {
  const boite = useRef<HTMLDivElement>(null);

  // ESC ferme uniquement si onClose est fourni (modale dismissable).
  useEffect(() => {
    if (!open || !onClose) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") onClose();
    };
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [open, onClose]);

  // Le focus entre dans la fenêtre (sauf si son contenu l'a déjà pris) et revient d'où il
  // venait à la fermeture.
  useEffect(() => {
    if (!open) return;
    const avant = document.activeElement as HTMLElement | null;
    if (boite.current && !boite.current.contains(avant)) boite.current.focus({ preventScroll: true });
    return () => {
      if (avant && document.contains(avant)) avant.focus({ preventScroll: true });
    };
  }, [open]);

  if (!open) return null;
  return (
    <Portal>
      <div
        className={cn("af-fond", onTop && "af-fond--devant")}
        onMouseDown={(e) => {
          // Clic sur le voile : ferme si la fenêtre peut l'être, et si le clic ne vient
          // pas du contenu (target === currentTarget).
          if (onClose && e.target === e.currentTarget) onClose();
        }}
      >
        <BandeDeplacement />
        <div
          ref={boite}
          tabIndex={-1}
          data-variante={variant}
          onKeyDown={garderTab}
          className="af-modale af-modale--nue af-defile"
          style={{ width: size === "sm" ? 400 : 480 }}
        >
          {onClose && (
            <button type="button" onClick={onClose} aria-label="Fermer" className="af-fermer">
              <X aria-hidden />
            </button>
          )}
          {children}
        </div>
      </div>
    </Portal>
  );
}
