/** Défilement animé, sauf si l'utilisateur refuse les mouvements. */
export const defilement = (): ScrollBehavior =>
  window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth';
