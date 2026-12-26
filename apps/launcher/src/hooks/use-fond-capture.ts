import { useEffect, useState, type CSSProperties } from "react";
import { shotBackground } from "../lib/screenshots";
import type { ScreenshotRecord } from "../lib/screenshots-types";

/**
 * Fond d'une vignette, posé seulement près de l'écran : une image de fond CSS n'a
 * pas de chargement différé, ouvrir la page lisait toutes les captures du joueur.
 */
export function useFondCapture(shot: ScreenshotRecord): {
  ref: (e: HTMLElement | null) => void;
  style: CSSProperties | undefined;
} {
  const [element, setElement] = useState<HTMLElement | null>(null);
  const [proche, setProche] = useState(false);
  useEffect(() => {
    if (!element) return;
    // La marge ne compte que si la racine est la zone qui défile.
    const observateur = new IntersectionObserver((vus) => setProche(vus.at(-1)?.isIntersecting ?? false), {
      root: element.closest(".reborn-shots-scroll"),
      rootMargin: "400px",
    });
    observateur.observe(element);
    return () => observateur.disconnect();
  }, [element]);
  return { ref: setElement, style: proche ? shotBackground(shot) : undefined };
}
