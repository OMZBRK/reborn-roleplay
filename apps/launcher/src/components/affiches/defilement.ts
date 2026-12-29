import { useEffect, useRef, type WheelEvent } from "react";

// Passer d'une vue à la suivante à la molette ou au clavier (Ouverture, Cartes).

/** Un cran de molette dépasse cela d'un seul coup, et passe tout de suite. */
const CRAN = 30;
/** Un pavé tactile envoie de petits pas : il en faut autant dans le même geste, un effleurement ne compte pas. */
const GLISSE = 100;
/** Deux crans plus espacés que cela sont deux gestes. */
const GESTE_MS = 200;
/** Après un passage, la molette se repose : le même geste n'en déclenche pas deux. */
const REPOS_MS = 700;

let dernierPassage = -REPOS_MS;

/** À poser en `onWheel` : un geste franc vers le bas, ou vers le haut une fois tout en haut de la page. */
export function useMolette(sens: "bas" | "haut", aller?: () => void) {
  const geste = useRef({ somme: 0, a: 0, bloque: false });
  /** Hauteur de la page au dernier défilement vu : le cran qui l'amène en haut la trouve déjà à 0. */
  const hauteur = useRef(0);
  useEffect(() => {
    if (sens !== "haut") return;
    const suivre = (e: Event) => {
      if (e.target instanceof Element && e.target.matches(".reborn-route-view")) hauteur.current = e.target.scrollTop;
    };
    document.addEventListener("scroll", suivre, { capture: true, passive: true });
    return () => document.removeEventListener("scroll", suivre, { capture: true });
  }, [sens]);
  return (e: WheelEvent<HTMLElement>) => {
    const maintenant = performance.now();
    const g = geste.current;
    if (maintenant - g.a > GESTE_MS) {
      g.somme = 0;
      g.bloque = false;
    }
    g.a = maintenant;
    // Un geste qui remonte encore la page ne la quitte pas : il en faut un autre.
    if (hauteur.current > 0) g.bloque = true;
    if (!aller || g.bloque || e.ctrlKey || maintenant - dernierPassage < REPOS_MS) return;
    const pas = sens === "bas" ? e.deltaY : -e.deltaY;
    g.somme = Math.max(0, g.somme + pas);
    if (pas <= CRAN && g.somme < GLISSE) return;
    g.somme = 0;
    dernierPassage = maintenant;
    aller();
  };
}

/** Vrai si une touche s'adresse à la page : ni raccourci, ni champ, ni fenêtre ouverte, ni commande
 *  (`partout` : même depuis un bouton, qui n'a que faire de Page suivante). */
export function estLibre(e: KeyboardEvent, partout = false): boolean {
  if (e.defaultPrevented || e.repeat || e.ctrlKey || e.metaKey || e.altKey || e.shiftKey) return false;
  if (document.querySelector('[aria-modal="true"]')) return false;
  const cible = e.target as Element | null;
  return !cible?.closest?.(partout ? "input, textarea, select, [contenteditable]" : "a, button, input, textarea, select, summary, [contenteditable]");
}
