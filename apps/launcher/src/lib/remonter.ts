/** Ramène en haut la page qui contient `element` ; d'un coup si le système demande moins d'animations. */
export function remonter(element: Element | null) {
  const calme = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  element?.closest(".reborn-route-view")?.scrollTo({ top: 0, behavior: calme ? "auto" : "smooth" });
}
