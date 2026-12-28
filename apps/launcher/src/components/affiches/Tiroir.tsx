import { useRef, type ReactNode, type RefObject } from "react";
import { cn } from "../../lib/cn";
import { useFermeture } from "./clavier";

type Props = {
  ouvert: boolean;
  onFermer: () => void;
  declencheur: RefObject<HTMLElement | null>;
  etiquette: string;
  id?: string;
  className?: string;
  children: ReactNode;
};

/** Volet pleine hauteur qui glisse à droite du menu ; Échap ou un clic à côté le ferment. */
export function Tiroir({ ouvert, onFermer, declencheur, etiquette, id, className, children }: Props) {
  const bloc = useRef<HTMLElement>(null);
  useFermeture(ouvert, onFermer, bloc, declencheur);
  if (!ouvert) return null;
  return (
    <aside ref={bloc} id={id} aria-label={etiquette} className={cn("af-tiroir af-defile", className)}>
      {children}
    </aside>
  );
}
