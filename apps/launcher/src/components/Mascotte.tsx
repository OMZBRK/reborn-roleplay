import { useEffect, useRef, useState } from "react";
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

/**
 * La boucle, décodée image par image sur une toile. Une balise <img> garde ses
 * 45 images décodées dans la mémoire de la carte graphique (275 Mo mesurés) et ne
 * se met pas en pause ; ici une seule image est gardée. La boucle tourne tant qu'on
 * peut la voir : elle s'arrête fenêtre cachée ou pendant une partie, et reprend là où
 * elle en était.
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
    let decodeur: ImageDecoder | null = null;

    async function jouer(ctx: CanvasRenderingContext2D) {
      const reponse = await fetch(src, { signal: arret.signal });
      if (arret.signal.aborted || !reponse.body) return;
      decodeur = new ImageDecoder({ data: reponse.body, type: "image/webp" });
      await decodeur.completed;
      const total = decodeur.tracks.selectedTrack?.frameCount ?? 0;
      for (let i = 0; total > 1 && !arret.signal.aborted; i = (i + 1) % total) {
        const debut = performance.now();
        const { image } = await decodeur.decode({ frameIndex: i });
        const duree = (image.duration ?? 66_000) / 1000;
        const { width, height } = ctx.canvas;
        ctx.clearRect(0, 0, width, height);
        ctx.drawImage(image, 0, 0, width, height);
        image.close();
        prete.current();
        await new Promise((r) => setTimeout(r, duree - (performance.now() - debut)));
        if (enPause.current) await new Promise<void>((r) => (reprendre.current = r));
      }
    }

    jouer(dessin).catch((e: unknown) => {
      if (!arret.signal.aborted) console.warn("[mascotte] boucle illisible, l'image fixe reste :", e);
    });
    return () => {
      arret.abort();
      reprendre.current?.();
      decodeur?.close();
    };
  }, [src]);

  return <canvas ref={toile} width={800} height={800} />;
}

const SANS_MOUVEMENT = "(prefers-reduced-motion: reduce)";

type Props = {
  pose: PoseMascotte;
  /** Côté de l'image en px ; à omettre si `className` fixe la largeur. */
  taille?: number;
  /** Grande mascotte d'une page vedette : boucle animée, chargée tout de suite. */
  vedette?: boolean;
  className?: string;
};

export function Mascotte({ pose, taille, vedette = false, className = "" }: Props) {
  const enJeu = useGameRunning();
  const [enBoucle, setEnBoucle] = useState(false);
  // Windows demande moins d'animations : l'image fixe reste seule.
  const animee =
    vedette && !window.matchMedia(SANS_MOUVEMENT).matches
      ? ANIMEES[`../assets/mascotte/${pose}-anime.webp`]
      : undefined;
  // Le WebKit des Mac anciens ne sait pas décoder image par image : l'image animée
  // ordinaire, et l'image fixe pendant une partie.
  const toile = "ImageDecoder" in window;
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
