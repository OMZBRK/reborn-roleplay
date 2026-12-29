import { useEffect, useRef, type KeyboardEvent, type RefObject } from "react";

/** Ce qui reçoit le focus, dans l'ordre de la page. */
export function focusables(racine: HTMLElement): HTMLElement[] {
  return Array.from(
    racine.querySelectorAll<HTMLElement>(
      'a[href], button:not([disabled]), summary, input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])',
    ),
  ).filter((el) => el.getClientRects().length > 0);
}

/** Garde Tab à l'intérieur d'un bloc : à poser en onKeyDown d'une fenêtre. */
export function garderTab(e: KeyboardEvent<HTMLElement>): void {
  if (e.key !== "Tab") return;
  const liste = focusables(e.currentTarget);
  if (!liste.length) {
    e.preventDefault();
    return;
  }
  const premier = liste[0];
  const dernier = liste[liste.length - 1];
  const ici = document.activeElement;
  if (e.shiftKey ? ici === premier || ici === e.currentTarget : ici === dernier) {
    e.preventDefault();
    (e.shiftKey ? dernier : premier).focus();
  }
}

/** Ctrl+F (Cmd+F) demandé à la page. Une fenêtre ouverte garde la main : rien ne bouge derrière elle. */
export function estCtrlF(e: globalThis.KeyboardEvent): boolean {
  if (!(e.ctrlKey || e.metaKey) || e.shiftKey || e.altKey || e.key.toLowerCase() !== "f") return false;
  return !e.defaultPrevented && !document.querySelector('[aria-modal="true"]');
}

/** Flèches, Début et Fin dans une liste de `n` éléments ; -1 si la touche ne concerne pas la liste. */
export function indexSuivant(touche: string, i: number, n: number, sens: "horizontal" | "vertical" | "deux" = "horizontal"): number {
  if (n === 0) return -1;
  const avant = sens === "horizontal" ? ["ArrowRight"] : sens === "vertical" ? ["ArrowDown"] : ["ArrowRight", "ArrowDown"];
  const arriere = sens === "horizontal" ? ["ArrowLeft"] : sens === "vertical" ? ["ArrowUp"] : ["ArrowLeft", "ArrowUp"];
  if (avant.includes(touche)) return (i + 1) % n;
  if (arriere.includes(touche)) return (i - 1 + n) % n;
  if (touche === "Home") return 0;
  if (touche === "End") return n - 1;
  return -1;
}

/**
 * Un bloc flottant se ferme avec Échap (le focus revient au bouton qui l'a ouvert) ou d'un
 * clic à côté. Le clic sur ce bouton est laissé au bouton, qui bascule tout seul.
 */
export function useFermeture(
  ouvert: boolean,
  fermer: () => void,
  bloc: RefObject<HTMLElement | null>,
  declencheur: RefObject<HTMLElement | null>,
): void {
  const action = useRef(fermer);
  action.current = fermer;
  useEffect(() => {
    if (!ouvert) return;
    const touche = (e: globalThis.KeyboardEvent) => {
      if (e.key !== "Escape" || e.defaultPrevented) return;
      e.preventDefault();
      action.current();
      declencheur.current?.focus();
    };
    const clic = (e: MouseEvent) => {
      const cible = e.target as Node;
      if (bloc.current?.contains(cible) || declencheur.current?.contains(cible)) return;
      action.current();
    };
    document.addEventListener("keydown", touche);
    document.addEventListener("mousedown", clic);
    return () => {
      document.removeEventListener("keydown", touche);
      document.removeEventListener("mousedown", clic);
    };
  }, [ouvert, bloc, declencheur]);
}
