// La boucle animée de la mascotte (components/Mascotte.tsx).
//
// Au premier tour, chaque image est décodée, posée sur une petite toile et rangée sur une planche,
// à côté des autres. Ensuite il n'y a plus rien à peindre : la planche passe, case après case,
// derrière une ouverture de la taille de la mascotte. Sur un PC occupé, la boucle coûte moitié moins
// que redessinée à chaque image ; sur un PC au calme, autant. Le reste est le prix d'une fenêtre qui
// change 15 fois par seconde : un point de 4 px qui clignote coûte pareil.
//
// Une planche pèse 12 Mo pour 45 images de 252 px. Une balise <img> garderait ses 45 images de
// 800 px (275 Mo mesurés) et ne se met pas en pause.
//
// La boucle tourne tant qu'on peut la voir : elle s'arrête fenêtre cachée, et reprend là où elle en
// était. Pendant une partie, la planche est rendue : il ne reste que l'image affichée.

import { useGameStore } from "../stores/game-store";
import { estPetitPc, Reserve } from "./images-gardees";
import { coin, etapes, format, imageA } from "./planche";

/** Toutes les images d'une boucle, à la taille affichée et déjà à la bonne lumière. */
type Planche = { toile: HTMLCanvasElement; cote: number; durees: number[]; perdue: boolean };

/** Hors de Chromium, une toile ne sait pas toujours peindre avec un filtre : il reste au style. */
export const PEINT_LA_LUMIERE = "filter" in CanvasRenderingContext2D.prototype;

function nouvelle(cote: number, total: number): Planche {
  const toile = document.createElement("canvas");
  [toile.width, toile.height] = format(total, cote);
  toile.style.cssText = "inset: 0 auto auto 0; filter: none; will-change: transform";
  const p: Planche = { toile, cote, durees: [], perdue: false };
  toile.addEventListener("contextlost", () => (p.perdue = true));
  return p;
}

function jeter({ toile }: Planche): void {
  toile.remove();
  // Rend la mémoire tout de suite, sans attendre le ramasse-miettes.
  toile.width = 0;
}

// La pose d'accueil et la dernière vue restent prêtes : au retour, rien à décoder. Pendant une
// partie, toute la mémoire est au jeu.
const RESERVE = new Reserve<Planche>(estPetitPc(), jeter);
useGameStore.subscribe((s) => {
  if (s.running) RESERVE.vider();
});

/** Attend `ms`, puis que la fenêtre soit visible ; un arrêt n'attend pas la fenêtre. */
async function attendre(ms: number, signal: AbortSignal): Promise<void> {
  await new Promise((r) => setTimeout(r, ms));
  if (!document.hidden || signal.aborted) return;
  await new Promise((r) => {
    document.addEventListener("visibilitychange", r, { once: true, signal });
    signal.addEventListener("abort", r, { once: true });
  });
}

/** Ce que montre chaque petite toile : elle reste en place quand la pose ou la lumière change. */
const PEINTES = new WeakMap<HTMLCanvasElement, string>();
/** Des pertes plus rapprochées se suivent ; au-delà, c'est une autre sortie de veille. */
const PERTES_LIEES_MS = 60_000;

type Boucle = {
  /** Petite toile : le premier tour, puis l'image laissée pendant une partie. */
  toile: HTMLCanvasElement;
  /** Ce derrière quoi passe la planche. */
  ouverture: HTMLElement;
  src: string;
  /** Le nom de sa lumière, et le filtre qui la peint (« none » : aucun). */
  lumiere: string;
  filtre: string;
  /** Pose d'accueil : gardée en priorité. */
  accueil: boolean;
  /** Vrai : une image est posée, l'image fixe peut se cacher. Faux : plus rien de juste, elle revient. */
  onPrete: (prete: boolean) => void;
};

/** Joue la boucle jusqu'à l'appel de la fonction rendue. */
export function jouerBoucle({ toile, ouverture, src, lumiere, filtre, accueil, onPrete }: Boucle): () => void {
  // Tenue en mémoire ordinaire : elle garde son image même si la carte graphique redémarre.
  const dessin = toile.getContext("2d", { willReadFrequently: true });
  if (!dessin) return () => {};
  const fin = new AbortController();
  const ecoute = { signal: fin.signal };
  let tour = new AbortController();
  let attente: number | undefined;
  let cote = 0;
  let suivante = 0;
  let pertes = 0;
  let dernierePerte = 0;
  const image = `${src} ${lumiere}`;
  // `defile` : la planche est complète et à l'écran. Sans lui, elle se remplit.
  let planche: Planche | null = null;
  let defile: Animation | null = null;

  /** Largeur à l'écran en vrais pixels, arrondie comme le fait le navigateur à cet endroit. */
  const largeur = () => {
    const { left, right } = toile.getBoundingClientRect();
    return Math.round(right * window.devicePixelRatio) - Math.round(left * window.devicePixelRatio);
  };
  // Le trait reste net et le dessin coûte moins. Plafond de 600 px, soit 300 px sur un écran à
  // 200 % (65 Mo au plus).
  const mesurer = () => Math.min(600, largeur());
  const cle = () => `${image} ${cote}`;

  /** L'une ou l'autre, dans la même image de l'écran : jamais les deux, jamais aucune. */
  const montrer = (quoi: HTMLElement) => {
    toile.style.visibility = quoi === toile ? "visible" : "hidden";
    ouverture.style.visibility = quoi === ouverture ? "visible" : "hidden";
  };

  /** Rien de juste sur la toile (jamais peinte, ou restée à la pose d'avant) : l'image fixe reprend la place. */
  const rendreLaPlace = () => {
    if (PEINTES.get(toile) === image) return;
    toile.style.visibility = ouverture.style.visibility = "hidden";
    onPrete(false);
  };

  const dimensionner = (taille: number) => {
    if (toile.width !== taille) toile.width = toile.height = taille;
  };

  /** Laisse à l'écran l'image du moment, et libère la planche : gardée pour plus tard, ou rendue. */
  const liberer = (garder: boolean) => {
    tour.abort();
    if (!planche) return;
    const p = planche;
    const bonne = defile !== null && !p.perdue;
    // Page quittée : plus rien à laisser à l'écran.
    if (toile.isConnected) {
      if (bonne) {
        const i = imageA(p.durees, Number(defile?.currentTime));
        const pixels = p.toile.getContext("2d")?.getImageData(...coin(i, p.cote), p.cote, p.cote);
        dimensionner(p.cote);
        if (pixels) dessin.putImageData(pixels, 0, 0);
        PEINTES.set(toile, image);
        suivante = (i + 1) % p.durees.length;
      }
      montrer(toile);
      rendreLaPlace();
    }
    defile?.cancel();
    planche = defile = null;
    if (!bonne || !garder) return jeter(p);
    // Sortie de sa page, sinon elle la retiendrait en entier.
    p.toile.remove();
    RESERVE.ranger(cle(), p, accueil);
  };

  const commencer = () => {
    liberer(false);
    cote = mesurer();
    // Pas encore de place à l'écran : l'observateur préviendra.
    if (!cote) return;
    if (useGameStore.getState().running) return rendreLaPlace();
    const gardee = RESERVE.prendre(cle());
    if (gardee && !gardee.perdue) return defiler(gardee);
    if (gardee) jeter(gardee);
    const { signal } = (tour = new AbortController());
    peindre(signal).catch((e: unknown) => {
      if (signal.aborted) return;
      console.warn("[mascotte] boucle illisible, l’image reste fixe :", e);
      liberer(false);
      rendreLaPlace();
    });
  };

  /** La carte graphique a redémarré (pilote, sortie de veille) : la planche est vide. On renonce à la quatrième
   *  d'affilée, pas à la quatrième en tout : un launcher reste ouvert des jours. */
  const refaire = () => {
    const t = performance.now();
    pertes = t - dernierePerte < PERTES_LIEES_MS ? pertes + 1 : 1;
    dernierePerte = t;
    if (pertes < 4) commencer();
    else liberer(false);
  };

  /** Le premier tour : décode, montre et range chaque image, à sa cadence. */
  async function peindre(signal: AbortSignal): Promise<void> {
    const reponse = await fetch(src, { signal });
    if (!reponse.body) return;
    const decodeur = new ImageDecoder({ data: reponse.body, type: "image/webp" });
    try {
      await decodeur.completed;
      const total = decodeur.tracks.selectedTrack?.frameCount ?? 0;
      if (total < 2 || signal.aborted) return;
      const p = (planche = nouvelle(cote, total));
      const range = p.toile.getContext("2d");
      if (!range) throw new Error("planche impossible à créer");
      ouverture.append(p.toile);
      for (let n = 0; n < total; n++) {
        const debut = performance.now();
        const i = suivante % total;
        const { image: grande } = await decodeur.decode({ frameIndex: i });
        p.durees[i] = (grande.duration ?? 66_000) / 1000;
        const reduite = await createImageBitmap(grande, {
          resizeWidth: p.cote,
          resizeHeight: p.cote,
          resizeQuality: "high",
        });
        grande.close();
        if (signal.aborted) return reduite.close();
        dimensionner(p.cote);
        // Après la taille, qui le remet à zéro.
        dessin!.filter = filtre;
        dessin!.clearRect(0, 0, p.cote, p.cote);
        dessin!.drawImage(reduite, 0, 0);
        PEINTES.set(toile, image);
        reduite.close();
        // D'une toile à l'autre par les pixels : dessinée, chaque image resterait en double chez la
        // carte graphique.
        range.putImageData(dessin!.getImageData(0, 0, p.cote, p.cote), ...coin(i, p.cote));
        suivante = (i + 1) % total;
        montrer(toile);
        onPrete(true);
        await attendre(p.durees[i] - (performance.now() - debut), signal);
        if (signal.aborted) return;
      }
      if (p.perdue) refaire();
      else defiler(p);
    } finally {
      decodeur.close();
    }
  }

  /** Met une case exactement à la taille de l'ouverture ; rend les étapes à cette taille. */
  function ajuster({ toile: t, durees, cote: c }: Planche) {
    const pixel = largeur() / window.devicePixelRatio / c;
    t.style.width = `${t.width * pixel}px`;
    t.style.height = `${t.height * pixel}px`;
    return etapes(durees, c, pixel);
  }

  function defiler(p: Planche): void {
    planche = p;
    ouverture.append(p.toile);
    p.toile.addEventListener("contextlost", () => planche === p && refaire(), ecoute);
    const { pas, debuts, duree } = ajuster(p);
    defile = p.toile.animate(pas, { duration: duree, iterations: Infinity });
    defile.currentTime = debuts[suivante % debuts.length];
    suivreVue();
    montrer(ouverture);
    onPrete(true);
  }

  const suivreVue = () => (document.hidden ? defile?.pause() : defile?.play());
  // Taille de la page, zoom, autre écran : la planche s'étire tout de suite, et n'est refaite à la
  // bonne taille qu'une fois le mouvement fini.
  const suivreTaille = () => {
    window.clearTimeout(attente);
    if (!largeur()) return;
    if (planche && defile) (defile.effect as KeyframeEffect).setKeyframes(ajuster(planche).pas);
    if (mesurer() !== cote) attente = window.setTimeout(commencer, cote ? 250 : 0);
  };
  const regard = new ResizeObserver(suivreTaille);
  regard.observe(toile);
  window.addEventListener("resize", suivreTaille, ecoute);
  document.addEventListener("visibilitychange", suivreVue, ecoute);
  const quitterJeu = useGameStore.subscribe((s, avant) => {
    if (s.running !== avant.running) commencer();
  });
  commencer();

  return () => {
    fin.abort();
    window.clearTimeout(attente);
    regard.disconnect();
    quitterJeu();
    liberer(!useGameStore.getState().running);
  };
}
