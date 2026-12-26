/** Délais communs à la console et au pont : les deux voyagent dans le même échange. */

/** Un serveur est en ligne si sa dernière nouvelle a moins de 15 s. */
export const EN_LIGNE_MS = 15_000;
/** Une commande ou un ordre qui n'est pas parti en 30 s ne part plus. */
export const EXPIRATION_MS = 30_000;
/** Délai laissé, après l'expiration, au retour de ce qui a déjà été remis. */
export const DELAI_RETOUR_MS = 15_000;
/** La page interroge chaque seconde : au-delà, plus personne ne regarde. */
export const REGARD_MS = 10_000;
