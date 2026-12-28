import { useEffect, useRef, type ReactNode } from "react";
import { ChevronLeft, ChevronRight, X } from "lucide-react";
import { garderTab } from "../affiches";
import { BandeDeplacement } from "../system/BandeDeplacement";
import { Portal } from "../system/Portal";

type Props = {
  etiquette: string;
  src: string;
  alt: string;
  onFermer: () => void;
  /** -1 : l'image d'avant, 1 : la suivante. Absent quand il n'y en a qu'une. */
  onAvancer?: (pas: number) => void;
  /** Une fenêtre est ouverte par-dessus : le clavier est à elle. */
  enPause?: boolean;
  /** Sous l'image : qui, quand, et les gestes. */
  children: ReactNode;
};

/**
 * Une image en grand, sur tout le launcher : flèches pour passer de l'une à
 * l'autre, Échap ou un clic à côté pour fermer. Le haut (44 px) reste libre :
 * il sert à déplacer la fenêtre.
 */
export function Visionneuse({ etiquette, src, alt, onFermer, onAvancer, enPause = false, children }: Props) {
  const cadre = useRef<HTMLDivElement>(null);
  const actions = useRef({ onFermer, onAvancer });
  actions.current = { onFermer, onAvancer };

  useEffect(() => {
    const avant = document.activeElement as HTMLElement | null;
    cadre.current?.focus({ preventScroll: true });
    return () => {
      if (avant && document.contains(avant)) avant.focus({ preventScroll: true });
    };
  }, []);

  useEffect(() => {
    if (enPause) return;
    const touche = (e: KeyboardEvent) => {
      if (e.defaultPrevented) return;
      if (e.key === "Escape") actions.current.onFermer();
      else if (e.key === "ArrowLeft") actions.current.onAvancer?.(-1);
      else if (e.key === "ArrowRight") actions.current.onAvancer?.(1);
      else return;
      e.preventDefault();
    };
    document.addEventListener("keydown", touche);
    return () => document.removeEventListener("keydown", touche);
  }, [enPause]);

  return (
    <Portal>
      <div ref={cadre} role="dialog" aria-modal="true" aria-label={etiquette} tabIndex={-1} className="out-vue" onKeyDown={garderTab}>
        <BandeDeplacement />
        <div
          className="out-vue-cadre"
          onMouseDown={(e) => {
            if (e.target === e.currentTarget) onFermer();
          }}
        >
          <img key={src} src={src} alt={alt} draggable={false} decoding="async" />
          {onAvancer && (
            <>
              <button type="button" className="out-vue-fleche" aria-label="Capture précédente" onClick={() => onAvancer(-1)}>
                <ChevronLeft aria-hidden />
              </button>
              <button type="button" className="out-vue-fleche" aria-label="Capture suivante" onClick={() => onAvancer(1)}>
                <ChevronRight aria-hidden />
              </button>
            </>
          )}
          <button type="button" className="out-vue-fermer" aria-label="Fermer" onClick={onFermer}>
            <X aria-hidden />
          </button>
        </div>
        <div className="out-vue-pied">{children}</div>
      </div>
    </Portal>
  );
}
