// Le launcher « au repos » : la fenêtre n'est pas devant, ou elle est cachée. Les boucles
// du style s'arrêtent, il n'y a plus d'image à redessiner pour elles. Tant que le joueur
// a le launcher devant lui, tout vit, même s'il ne touche à rien.
//
//   CSS   <html data-repos> fige le carré « mise à jour prête » (affiches/coque.css)
//
// La mascotte n'en dépend pas : elle bouge tant qu'on peut la voir (Mascotte.tsx).

function verifier(): void {
  document.documentElement.toggleAttribute("data-repos", document.hidden || !document.hasFocus());
}

/** À appeler une fois, au démarrage. */
export function suivreRepos(): void {
  window.addEventListener("focus", verifier);
  window.addEventListener("blur", verifier);
  document.addEventListener("visibilitychange", verifier);
  verifier();
}
