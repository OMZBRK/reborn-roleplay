import type { CSSProperties, ReactNode } from "react";
import { cn } from "../../lib/cn";
import { garderPhoto } from "../../lib/images-gardees";
import { PHOTOS, type NomPhoto } from "./images";

/** Page affiche : un décor plein cadre qui passe sous le menu. Ses enfants se placent en absolu dans 1280 × 800. */
export function Scene({ children, className }: { children: ReactNode; className?: string }) {
  return <div className={cn("af-scene", className)}>{children}</div>;
}

type PropsPlan = {
  photo: NomPhoto;
  /** Ce que montre la photo ; vide si elle ne fait que décorer. */
  alt?: string;
  className?: string;
  style?: CSSProperties;
};

/** Une photo du style, à la bonne taille pour l'écran ; on en empile deux (ciel, titre, premier plan). */
export function Plan({ photo, alt = "", className, style }: PropsPlan) {
  const p = PHOTOS[photo];
  return (
    <img
      className={cn("af-plan", className)}
      src={p.src}
      srcSet={`${p.src} 1x, ${p.net} 2x`}
      width={p.largeur}
      height={p.hauteur}
      alt={alt}
      decoding="async"
      draggable={false}
      style={style}
      onLoad={(e) => garderPhoto(e.currentTarget)}
    />
  );
}

/** Dégradé posé sur une photo pour garder le texte lisible ; `fond` est une valeur CSS `background`. */
export function Voile({ fond, className }: { fond?: string; className?: string }) {
  return <div aria-hidden className={cn("af-voile", className)} style={fond ? { background: fond } : undefined} />;
}
