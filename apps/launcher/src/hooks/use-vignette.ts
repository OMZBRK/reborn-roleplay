import { useEffect, useState } from "react";
import { demanderVignette, renoncerVignette, tenirVignette } from "../lib/screenshots";
import type { ScreenshotRecord } from "../lib/screenshots-types";

/**
 * Image réduite d'une capture, demandée seulement près de l'écran : ouvrir la
 * page ne doit pas fabriquer ni lire les vignettes de tout le dossier.
 */
export function useVignette(shot: ScreenshotRecord): {
  ref: (e: HTMLImageElement | null) => void;
  src: string | undefined;
  onLoad: () => void;
  onError: () => void;
} {
  const [element, setElement] = useState<HTMLImageElement | null>(null);
  const [proche, setProche] = useState(false);
  const [src, setSrc] = useState<string>();

  useEffect(() => {
    if (!element) return;
    // La marge ne compte que si la racine est la zone qui défile.
    const observateur = new IntersectionObserver((vus) => setProche(vus.at(-1)?.isIntersecting ?? false), {
      root: element.closest(".reborn-route-view"),
      rootMargin: "400px",
    });
    observateur.observe(element);
    return () => observateur.disconnect();
  }, [element]);

  // L'objet, pas sa clé : « Actualiser » refait la liste, et redonne sa chance à une vignette
  // ratée même sous les yeux. Déjà connue, l'adresse est la même : rien ne bouge à l'écran.
  useEffect(() => {
    if (!proche) return setSrc(undefined);
    return demanderVignette(shot, setSrc);
  }, [proche, shot]);

  return {
    ref: setElement,
    src,
    onLoad: () => {
      if (src && src !== shot.src) tenirVignette(src);
    },
    onError: () => {
      if (src && src !== shot.src) setSrc(renoncerVignette(shot));
    },
  };
}
