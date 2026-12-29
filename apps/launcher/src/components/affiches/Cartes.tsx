import { useEffect, useRef, type KeyboardEvent as Touche, type MouseEvent as Clic, type ReactNode } from "react";
import { Link } from "react-router";
import { ChevronUp } from "lucide-react";
import { cn } from "../../lib/cn";
import { estLibre, useMolette } from "./defilement";
import { TitrePage } from "./TitrePage";

export type Carte = {
  id: string;
  nom: string;
  /** La seule petite ligne de la carte : « 10 règles ». */
  detail: string;
  adresse: string;
  /** Silhouette, en grand derrière le nom : un <Emblem> ou un pictogramme lucide. */
  dessin: ReactNode;
};

type Props = {
  titre: string;
  cartes: readonly Carte[];
  colonnes?: 2 | 3 | 4;
  /** Revenir à l'ouverture : bouton flèche, molette ou Page précédente en haut de la page. */
  monter: { etiquette: string; aller: () => void };
  /** La carte d'où l'on revient : elle reprend le focus. */
  revenu?: string | null;
  /** Entre le titre et la flèche : une <Recherche>. */
  droite?: ReactNode;
  /** À la place des cartes : les résultats d'une recherche. */
  children?: ReactNode;
};

/** Toutes les entrées d'une page à lire, en cartes numérotées. */
export function Cartes({ titre, cartes, colonnes = 3, monter, revenu, droite, children }: Props) {
  const page = useRef<HTMLDivElement>(null);
  // Une recherche en cours ne se perd pas à la molette : seul le bouton la quitte.
  const monterSeul = children ? undefined : monter.aller;
  const aller = useRef(monterSeul);
  aller.current = monterSeul;
  const molette = useMolette("haut", monterSeul);

  useEffect(() => {
    const touche = (e: KeyboardEvent) => {
      if (!aller.current || e.key !== "PageUp" || !estLibre(e, true)) return;
      if ((page.current?.closest(".reborn-route-view")?.scrollTop ?? 0) > 0) return;
      e.preventDefault();
      aller.current();
    };
    window.addEventListener("keydown", touche);
    return () => window.removeEventListener("keydown", touche);
  }, []);

  return (
    <div ref={page} className="af-cartes" onWheel={molette}>
      <TitrePage
        droite={
          <div className="af-cartes-droite">
            {droite}
            <button type="button" className="af-fleche" aria-label={monter.etiquette} onClick={monter.aller}>
              <ChevronUp aria-hidden />
            </button>
          </div>
        }
      >
        {titre}
      </TitrePage>
      {children ?? (
        <ul className={cn("af-cartes-grille", `af-cartes-grille--${colonnes}`)}>
          {cartes.map((c, i) => (
            <li key={c.id}>
              <Link
                to={c.adresse}
                state={{ de: "cartes" }}
                className="af-carte"
                draggable={false}
                onClick={siDouble}
                onKeyDown={siTenue}
                ref={c.id === revenu ? prendreFocus : undefined}
              >
                <span className="af-carte-dessin" aria-hidden>
                  {c.dessin}
                </span>
                <span className="af-carte-numero" aria-hidden>
                  {i + 1}
                </span>
                <strong>{c.nom}</strong>
                <small>{c.detail}</small>
              </Link>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

// Une carte ne s'ouvre qu'une fois : ouverte deux fois de suite, elle laisse deux pas dans
// l'historique, et le premier Retour semble ne rien faire.
const siDouble = (e: Clic) => {
  if (e.detail > 1) e.preventDefault();
};
const siTenue = (e: Touche) => {
  if (e.repeat && e.key === "Enter") e.preventDefault();
};

const prendreFocus = (el: HTMLAnchorElement | null) => el?.focus({ preventScroll: true });
