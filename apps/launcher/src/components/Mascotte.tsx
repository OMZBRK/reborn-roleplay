import { useEffect, useId, useRef, useState, type CSSProperties } from "react";
import { motion } from "framer-motion";
import boutique from "../assets/mascotte/boutique.webp";
import documentation from "../assets/mascotte/documentation.webp";
import lore from "../assets/mascotte/lore.webp";
import nuage from "../assets/mascotte/nuage.webp";
import oups from "../assets/mascotte/oups.webp";
import reglement from "../assets/mascotte/reglement.webp";
import salut from "../assets/mascotte/salut.webp";
import veilleur from "../assets/mascotte/veilleur.webp";
import { jouerBoucle, PEINT_LA_LUMIERE } from "../lib/boucle-mascotte";
import { garderPhoto } from "../lib/images-gardees";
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

const OUVERTURE: CSSProperties = {
  position: "absolute",
  inset: 0,
  zIndex: 1,
  overflow: "hidden",
  visibility: "hidden",
  ...(!PEINT_LA_LUMIERE && { filter: "var(--mascotte-lumiere, none)" }),
};

type PropsBoucle = Pick<Parameters<typeof jouerBoucle>[0], "src" | "filtre" | "lumiere" | "accueil" | "onPrete">;

/** La boucle, image par image (lib/boucle-mascotte.ts). Sa lumière est peinte avec elle. */
function Boucle({ src, filtre, lumiere, accueil, onPrete }: PropsBoucle) {
  const toile = useRef<HTMLCanvasElement>(null);
  const ouverture = useRef<HTMLDivElement>(null);
  const prete = useRef(onPrete);

  useEffect(() => {
    if (!toile.current || !ouverture.current) return;
    return jouerBoucle({
      toile: toile.current,
      ouverture: ouverture.current,
      src,
      filtre: PEINT_LA_LUMIERE ? filtre : "none",
      lumiere,
      accueil,
      onPrete: prete.current,
    });
  }, [src, filtre, lumiere, accueil]);

  return (
    <>
      <canvas ref={toile} style={PEINT_LA_LUMIERE ? { filter: "none" } : undefined} />
      <div ref={ouverture} style={OUVERTURE} />
    </>
  );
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
  const source = animee && !toile && !enJeu ? animee : IMAGES[pose];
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
          onLoad={(e) => garderPhoto(e.currentTarget)}
        />
      )}
      {/* loading avant src : React pose les attributs dans cet ordre. */}
      <img
        className={animee && enBoucle ? "reborn-mascotte-cachee" : undefined}
        loading={vedette ? "eager" : "lazy"}
        decoding={vedette ? "auto" : "async"}
        src={source}
        alt=""
        width={800}
        height={800}
        draggable={false}
        onLoad={(e) => source === IMAGES[pose] && garderPhoto(e.currentTarget)}
      />
      {animee && toile && (
        <Boucle
          src={animee}
          filtre={lumiere === "jour" ? "none" : `url(#${filtre})`}
          lumiere={lumiere}
          accueil={vedette}
          onPrete={() => setEnBoucle(true)}
        />
      )}
    </motion.div>
  );
}
