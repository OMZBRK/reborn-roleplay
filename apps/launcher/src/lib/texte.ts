/** Espaces insécables autour de la ponctuation : jamais un « : » ou un guillemet seul en début de ligne. */
export function insecables(texte: string): string {
  return texte.replace(/« /g, "«\u00a0").replace(/ (?=[»:;?!%€])/g, "\u00a0");
}

/**
 * Raccourcit un texte à `max` lettres, toujours après un vrai mot : jamais au milieu, ni sur
 * « un… » ou « l… ». Un texte déjà coupé par l'API (il finit par « … ») perd son bout de mot.
 */
export function couper(texte: string, max: number): string {
  const net = texte.trim();
  if (net.length <= max && !/(?:…|\.\.\.)$/.test(net)) return net;
  const mots = net.slice(0, max + 1).replace(/\s*\S*$/, "");
  return `${mots.replace(/(?:\s+\S{1,3})+$/, "").replace(/[\s,;:.…]+$/, "")}…`;
}
