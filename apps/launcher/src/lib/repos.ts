import { useSyncExternalStore } from "react";

// Le launcher « au repos » : la fenêtre n'est pas devant, elle est cachée, ou
// personne n'a touché à rien depuis APRES_MS. Plus rien ne bouge à l'écran, donc
// plus aucune image à redessiner : sur une puce graphique intégrée, un seul halo
// qui bat coûtait 5 % de processeur en continu (retour de joueur, 26/12/2026).
//
//   CSS   <html data-repos> fige les boucles décoratives (globals.css, « Repos »)
//   React useRepos(), pour ce que le CSS ne sait pas figer (Mascotte.tsx)

const APRES_MS = 20_000;
const GESTES = ["pointermove", "pointerdown", "wheel", "keydown", "touchstart"] as const;

let repos = false;
let minuteur = 0;
let dernierGeste = 0;
const abonnes = new Set<() => void>();

function poser(valeur: boolean): void {
  if (valeur === repos) return;
  repos = valeur;
  document.documentElement.toggleAttribute("data-repos", valeur);
  for (const prevenir of abonnes) prevenir();
}

/** Un seul minuteur : au bout, il se repose pour le temps qui manque depuis le dernier geste. */
function verifier(): void {
  const reste = dernierGeste + APRES_MS - Date.now();
  if (reste > 0) minuteur = window.setTimeout(verifier, reste);
  else {
    minuteur = 0;
    poser(true);
  }
}

function geste(): void {
  if (document.hidden || !document.hasFocus()) return;
  dernierGeste = Date.now();
  if (!minuteur) minuteur = window.setTimeout(verifier, APRES_MS);
  poser(false);
}

/** À appeler une fois, au démarrage. */
export function suivreRepos(): void {
  for (const nom of GESTES) window.addEventListener(nom, geste, { passive: true, capture: true });
  window.addEventListener("focus", geste);
  window.addEventListener("blur", () => poser(true));
  document.addEventListener("visibilitychange", () => (document.hidden ? poser(true) : geste()));
  if (document.hasFocus() && !document.hidden) geste();
  else poser(true);
}

export function useRepos(): boolean {
  return useSyncExternalStore(
    (prevenir) => {
      abonnes.add(prevenir);
      return () => abonnes.delete(prevenir);
    },
    () => repos,
  );
}
