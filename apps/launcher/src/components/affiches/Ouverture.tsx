import { useEffect, useRef, type ReactNode } from "react";
import { ChevronDown } from "lucide-react";
import { cn } from "../../lib/cn";
import { Mascotte, type LumiereMascotte, type PoseMascotte } from "../Mascotte";
import { Plan, Voile } from "./Scene";
import { estLibre, useMolette } from "./defilement";
import { PHOTOS, type NomPhoto } from "./images";

/** Le premier plan détouré d'une photo, s'il existe : « sceneBoutique », « sceneBoutiqueDevant ». */
const premierPlan = (photo: NomPhoto): NomPhoto | null => {
  const nom = `${photo}Devant`;
  return nom in PHOTOS ? (nom as NomPhoto) : null;
};

type Props = {
  /** Un mot, écrit en capitales géantes. */
  titre: string;
  phrase: ReactNode;
  pose: PoseMascotte;
  /** Une photo de 1080 × 800 ; son premier plan (« …Devant ») passe devant le titre. */
  photo: NomPhoto;
  /** L'heure de la photo : la mascotte prend la même lumière. */
  lumiere?: LumiereMascotte;
  /** Petit repère en haut à gauche, à la hauteur des boutons de fenêtre. */
  repere?: string;
  /** La page continue dessous : bouton flèche, molette, Entrée ou Page suivante y mènent. */
  suite?: { etiquette: string; aller: () => void };
  className?: string;
  /** Sous la phrase, ou posé en absolu dans la page. */
  children?: ReactNode;
};

/** L'affiche qui ouvre une page : grand titre à gauche, mascotte à droite, vraie photo derrière. */
export function Ouverture({ titre, phrase, pose, photo, lumiere = "couchant", repere, suite, className, children }: Props) {
  const devant = premierPlan(photo);
  const aller = useRef(suite?.aller);
  aller.current = suite?.aller;
  const molette = useMolette("bas", suite?.aller);

  useEffect(() => {
    const touche = (e: KeyboardEvent) => {
      if (!aller.current || !estLibre(e, e.key === "PageDown")) return;
      if (e.key !== "PageDown" && e.key !== "ArrowDown" && e.key !== "Enter") return;
      e.preventDefault();
      aller.current();
    };
    window.addEventListener("keydown", touche);
    return () => window.removeEventListener("keydown", touche);
  }, []);

  return (
    <div className={cn("af-ouverture", className)} onWheel={molette}>
      <Plan photo={photo} />
      <h1 className="af-monte" data-titre-page tabIndex={-1}>
        {titre}
      </h1>
      {devant && <Plan photo={devant} />}
      <Voile />
      {repere && (
        <p className="af-lieu">
          <i className="af-point" aria-hidden />
          {repere}
        </p>
      )}
      <Mascotte vedette pose={pose} lumiere={lumiere} />
      <div className="af-ouverture-texte af-pose">
        <p className="af-ouverture-phrase">{phrase}</p>
        {children}
      </div>
      {suite && (
        <button type="button" className="af-fleche af-ouverture-suite" aria-label={suite.etiquette} onClick={suite.aller}>
          <ChevronDown aria-hidden />
        </button>
      )}
    </div>
  );
}
