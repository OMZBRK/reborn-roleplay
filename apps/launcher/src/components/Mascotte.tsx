import { motion } from "framer-motion";
import boutique from "../assets/mascotte/boutique.webp";
import documentation from "../assets/mascotte/documentation.webp";
import lore from "../assets/mascotte/lore.webp";
import oups from "../assets/mascotte/oups.webp";
import reglement from "../assets/mascotte/reglement.webp";
import salut from "../assets/mascotte/salut.webp";
import { useGameRunning } from "../stores/game-store";

// La mascotte Reborn. Des images carrées de 800 px, toutes au même cadrage
// (pieds au même endroit) : on peut changer de pose, ou passer de l'image
// animée à l'image fixe, sans que rien ne bouge.
//
//   reglement, lore          pages vedettes (SplashHeader), en grand et animées
//   boutique, documentation  sections pas encore ouvertes
//   salut                    pages vides
//   oups                     erreurs
//
// Fichiers d'une pose :
//   <pose>.webp        l'image fixe
//   <pose>-anime.webp  la boucle (poses vedettes)
//   <pose>-ombre.webp  l'ombre au sol, seule et fixe (poses vedettes). Posée
//                      sous l'image, fixe ou animée : elle reste lisse et ne
//                      bouge pas pendant la boucle.
// Une pose sans fichier d'ombre a son ombre dessinée dans l'image.
//
// Décorative : le texte à côté dit déjà tout, les lecteurs d'écran l'ignorent.

const IMAGES = { reglement, lore, boutique, documentation, salut, oups };

export type PoseMascotte = keyof typeof IMAGES;

// Boucles animées, présentes seulement pour certaines poses (<pose>-anime.webp).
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

type Props = {
  pose: PoseMascotte;
  /** Côté de l'image en px ; à omettre si `className` fixe la largeur. */
  taille?: number;
  /** Grande mascotte d'une page vedette : boucle animée, chargée tout de suite. */
  vedette?: boolean;
  className?: string;
};

export function Mascotte({ pose, taille, vedette = false, className = "" }: Props) {
  // Une image animée ne se met pas en pause en CSS : pendant une partie on
  // rend l'image fixe, pour laisser le processeur à Minecraft.
  const enJeu = useGameRunning();
  const animee = vedette && !enJeu ? ANIMEES[`../assets/mascotte/${pose}-anime.webp`] : undefined;
  const ombre = OMBRES[`../assets/mascotte/${pose}-ombre.webp`];

  return (
    <motion.div
      aria-hidden
      className={`reborn-mascotte ${className}`}
      style={taille ? { ["--mascotte-taille" as string]: `${taille}px` } : undefined}
      initial={{ opacity: 0, y: vedette ? 28 : 12 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{
        duration: vedette ? 0.8 : 0.45,
        delay: vedette ? 0.35 : 0.05,
        ease: [0.16, 1, 0.3, 1],
      }}
    >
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
      <picture>
        {/* Windows demande moins d'animations : l'image fixe reste seule. */}
        {animee && (
          <source media="(prefers-reduced-motion: no-preference)" srcSet={animee} type="image/webp" />
        )}
        {/* loading avant src : React pose les attributs dans cet ordre. */}
        <img
          loading={vedette ? "eager" : "lazy"}
          decoding={vedette ? "auto" : "async"}
          src={IMAGES[pose]}
          alt=""
          width={800}
          height={800}
          draggable={false}
        />
      </picture>
    </motion.div>
  );
}
