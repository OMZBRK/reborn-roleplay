import { useEffect, useId, useRef, useState } from "react";
import { motion } from "framer-motion";
import boutique from "../assets/mascotte/boutique.webp";
import documentation from "../assets/mascotte/documentation.webp";
import lore from "../assets/mascotte/lore.webp";
import nuage from "../assets/mascotte/nuage.webp";
import oups from "../assets/mascotte/oups.webp";
import reglement from "../assets/mascotte/reglement.webp";
import salut from "../assets/mascotte/salut.webp";
import veilleur from "../assets/mascotte/veilleur.webp";
import { useGameRunning } from "../stores/game-store";

// La mascotte Reborn. Des images carrées de 800 px, toutes au même cadrage
// (pieds au même endroit) : on peut changer de pose, ou passer de l'image
// animée à l'image fixe, sans que rien ne bouge.
//
//   salut                    accueil, pages vides
//   veilleur                 accueil du candidat : il garde la Grande Porte
//   reglement, lore          pages à lire
//   nuage                    patch notes
//   boutique, documentation  boutique, documentation
//   oups                     erreurs, serveur fermé
//
// Fichiers d'une pose (faits par tools/mascotte) :
//   <pose>.webp        l'image fixe, sans son ombre
//   <pose>-anime.webp  la boucle de 3 s
//   <pose>-ombre.webp  l'ombre au sol, seule et fixe. Posée sous l'image, fixe ou
//                      animée : elle reste lisse et ne bouge pas pendant la boucle.
//
// Elle est toujours vivante : toutes les poses ont leur boucle. L'image fixe ne reste
// seule que si le système demande moins d'animations.
//
// Décorative : le texte à côté dit déjà tout, les lecteurs d'écran l'ignorent.

const IMAGES = { salut, veilleur, reglement, lore, nuage, boutique, documentation, oups };

export type PoseMascotte = keyof typeof IMAGES;

/** Heure du décor derrière elle : sa lumière suit celle de la photo. */
export type LumiereMascotte = "jour" | "couchant" | "soir" | "nuit";

// Couleurs de la scène, mesurées sur la maquette (multiplication et décalage par canal,
// en rouge, vert, bleu). Un filtre fixe : il ne bouge pas, la carte graphique s'en charge.
const LUMIERES: Record<Exclude<LumiereMascotte, "jour">, readonly [number, number][]> = {
  couchant: [[0.9, 0.027], [0.87, -0.035], [0.8, -0.02]],
  soir: [[0.9, 0.016], [0.86, -0.06], [0.78, -0.016]],
  nuit: [[0.64, -0.024], [0.71, -0.024], [0.94, -0.016]],
};

const matrice = (l: readonly [number, number][]) =>
  l.map(([k, d], i) => [0, 1, 2, 3].map((j) => (i === j ? k : 0)).join(" ") + ` ${d}`).join(" ") + " 0 0 0 1 0";

// Boucles animées (<pose>-anime.webp).
const ANIMEES = import.meta.glob<string>("../assets/mascotte/*-anime.webp", {
  eager: true,
  query: "?url",
  import: "default",
});

// Ombres au sol à part, sous l'image (<pose>-ombre.webp).
const OMBRES = import.meta.glob<string>("../assets/mascotte/*-ombre.webp", {
  eager: true,
  query: "?url",
  import: "default",
});

/**
 * La boucle, dessinée image par image sur une toile. Au premier tour, chaque image est
 * décodée puis gardée à la taille affichée (18 Mo en tout pour 45 images de 315 px) ; aux
 * tours suivants il ne reste qu'à la poser, et le fichier décodé est rendu à la mémoire.
 * Une balise <img> garderait ses 45 images de 800 px (275 Mo mesurés) et ne se met pas en
 * pause. La boucle tourne tant qu'on peut la voir : elle s'arrête fenêtre cachée ou
 * pendant une partie, et reprend là où elle en était.
 */
function Boucle({ src, pause, onPrete }: { src: string; pause: boolean; onPrete: () => void }) {
  const toile = useRef<HTMLCanvasElement>(null);
  const reprendre = useRef<(() => void) | null>(null);
  const enPause = useRef(pause);
  const prete = useRef(onPrete);

  useEffect(() => {
    const suivre = () => {
      enPause.current = pause || document.hidden;
      if (!enPause.current) reprendre.current?.();
    };
    suivre();
    document.addEventListener("visibilitychange", suivre);
    return () => document.removeEventListener("visibilitychange", suivre);
  }, [pause]);

  useEffect(() => {
    const dessin = toile.current?.getContext("2d", { willReadFrequently: true });
    if (!dessin) return;
    const arret = new AbortController();
    let images: { image: ImageBitmap; duree: number }[] = [];

    // La toile a la taille affichée : le trait reste net et le dessin coûte moins. Plafond de
    // 600 px, soit 300 px sur un écran à 200 % (65 Mo gardés au plus).
    const cote = (c: HTMLCanvasElement) =>
      Math.min(600, Math.round(c.clientWidth * window.devicePixelRatio)) || 300;

    async function jouer(ctx: CanvasRenderingContext2D) {
      const { canvas } = ctx;
      while (!arret.signal.aborted) {
        const taille = cote(canvas);
        const garde: typeof images = [];
        images = garde;
        const reponse = await fetch(src, { signal: arret.signal });
        if (!reponse.body) return;
        const decodeur = new ImageDecoder({ data: reponse.body, type: "image/webp" });
        let total: number;
        try {
          await decodeur.completed;
          total = decodeur.tracks.selectedTrack?.frameCount ?? 0;
          for (let i = 0; i < total && !arret.signal.aborted; i++) {
            const debut = performance.now();
            const { image } = await decodeur.decode({ frameIndex: i });
            const duree = (image.duration ?? 66_000) / 1000;
            const reduite = await createImageBitmap(image, {
              resizeWidth: taille,
              resizeHeight: taille,
              resizeQuality: "high",
            });
            image.close();
            garde.push({ image: reduite, duree });
            await poser(ctx, reduite, duree, debut);
          }
        } finally {
          decodeur.close();
        }
        if (total < 2) return;
        // Tours suivants : refaits seulement si la taille à l'écran change (autre écran, zoom).
        while (!arret.signal.aborted && cote(canvas) === taille) {
          for (const { image, duree } of garde) {
            if (arret.signal.aborted) break;
            await poser(ctx, image, duree, performance.now());
          }
        }
        for (const { image } of garde) image.close();
      }
    }

    /** Dessine une image, puis attend la fin de sa durée (et de la pause). */
    async function poser(ctx: CanvasRenderingContext2D, image: ImageBitmap, duree: number, debut: number) {
      const { canvas } = ctx;
      if (canvas.width !== image.width) canvas.width = canvas.height = image.width;
      ctx.clearRect(0, 0, canvas.width, canvas.height);
      ctx.drawImage(image, 0, 0);
      prete.current();
      await new Promise((r) => setTimeout(r, duree - (performance.now() - debut)));
      if (enPause.current && !arret.signal.aborted) await new Promise<void>((r) => (reprendre.current = r));
    }

    jouer(dessin).catch((e: unknown) => {
      if (!arret.signal.aborted) console.warn("[mascotte] boucle illisible, l’image fixe reste :", e);
    });
    return () => {
      arret.abort();
      reprendre.current?.();
      for (const { image } of images) image.close();
    };
  }, [src]);

  return <canvas ref={toile} width={800} height={800} />;
}

const SANS_MOUVEMENT = "(prefers-reduced-motion: reduce)";

type Props = {
  pose: PoseMascotte;
  /** Côté de l'image en px (180 par défaut) ; à omettre si le CSS de la page fixe la largeur. */
  taille?: number;
  /** Couleurs de l'heure du décor : couchant, soir ou nuit. Rien : sa lumière d'origine. */
  lumiere?: LumiereMascotte;
  /** Première image de la page : chargée tout de suite, entrée plus ample. */
  vedette?: boolean;
  className?: string;
};

export function Mascotte({ pose, taille, lumiere = "jour", vedette = false, className = "" }: Props) {
  const filtre = `mascotte${useId().replace(/[^\w-]/g, "")}`;
  const enJeu = useGameRunning();
  const [enBoucle, setEnBoucle] = useState(false);
  // Windows demande moins d'animations : l'image fixe reste seule.
  const animee = window.matchMedia(SANS_MOUVEMENT).matches
    ? undefined
    : ANIMEES[`../assets/mascotte/${pose}-anime.webp`];
  // Le WebKit des Mac anciens ne sait pas décoder image par image : l'image animée
  // ordinaire, et l'image fixe pendant une partie.
  const toile = "ImageDecoder" in window;
  const ombre = OMBRES[`../assets/mascotte/${pose}-ombre.webp`];

  return (
    <motion.div
      aria-hidden
      className={`reborn-mascotte ${className}`}
      style={{
        ...(taille && { ["--mascotte-taille" as string]: `${taille}px` }),
        ...(lumiere !== "jour" && { ["--mascotte-lumiere" as string]: `url(#${filtre})` }),
      }}
      initial={{ opacity: 0, y: vedette ? 28 : 12 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{
        duration: vedette ? 0.8 : 0.45,
        delay: vedette ? 0.35 : 0.05,
        ease: [0.16, 1, 0.3, 1],
      }}
    >
      {lumiere !== "jour" && (
        <svg width="0" height="0" className="reborn-mascotte-filtre">
          <filter id={filtre} colorInterpolationFilters="sRGB">
            <feColorMatrix type="matrix" values={matrice(LUMIERES[lumiere])} />
          </filter>
        </svg>
      )}
      {ombre && (
        <img
          className="reborn-mascotte-ombre"
          src={ombre}
          alt=""
          width={800}
          height={800}
          draggable={false}
        />
      )}
      {/* loading avant src : React pose les attributs dans cet ordre. */}
      <img
        className={animee && enBoucle ? "reborn-mascotte-cachee" : undefined}
        loading={vedette ? "eager" : "lazy"}
        decoding={vedette ? "auto" : "async"}
        src={animee && !toile && !enJeu ? animee : IMAGES[pose]}
        alt=""
        width={800}
        height={800}
        draggable={false}
      />
      {animee && toile && (
        <Boucle src={animee} pause={enJeu} onPrete={() => setEnBoucle(true)} />
      )}
    </motion.div>
  );
}
