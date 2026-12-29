// Une planche : les images d'une boucle rangées côte à côte. Ici, seulement les calculs.

/** 45 images font 9 × 5 cases, sans case vide. */
export const COLONNES = 9;
/** Entre deux cases, en pixels : une image ne déborde pas sur sa voisine. */
const ECART = 2;

/** Coin d'une case sur la planche, en pixels de la planche. */
export function coin(i: number, cote: number): [number, number] {
  return [(i % COLONNES) * (cote + ECART), Math.floor(i / COLONNES) * (cote + ECART)];
}

/** Largeur et hauteur d'une planche de `total` images. */
export function format(total: number, cote: number): [number, number] {
  return [COLONNES * (cote + ECART), Math.ceil(total / COLONNES) * (cote + ECART)];
}

/**
 * L'animation d'une planche : chaque image reste sa durée, puis la suivante arrive d'un coup.
 * `pixel` : la taille en px CSS d'un pixel de la planche. Des déplacements en px et pas en % : au
 * moindre arrondi, l'image tomberait entre deux pixels de l'écran et deviendrait floue.
 */
export function etapes(durees: readonly number[], cote: number, pixel: number): { pas: Keyframe[]; debuts: number[]; duree: number } {
  const duree = durees.reduce((t, d) => t + d, 0);
  const debuts: number[] = [];
  let debut = 0;
  const pas: Keyframe[] = durees.map((d, i) => {
    debuts.push(debut);
    debut += d;
    const [x, y] = coin(i, cote);
    return { offset: debuts[i] / duree, easing: "step-end", transform: `translate(${-x * pixel}px, ${-y * pixel}px)` };
  });
  pas.push({ ...pas[pas.length - 1], offset: 1 });
  return { pas, debuts, duree };
}

/** L'image à l'écran `ms` après le départ, tours compris. */
export function imageA(durees: readonly number[], ms: number): number {
  let reste = ms % durees.reduce((t, d) => t + d, 0);
  let i = 0;
  while (i < durees.length - 1 && reste >= durees[i]) reste -= durees[i++];
  return i;
}
