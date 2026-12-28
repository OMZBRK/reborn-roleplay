import { useState } from "react";
import { ArrowDown, BookOpen } from "lucide-react";
import { Bouton, Plan, Voile } from "../components/affiches";
import { cn } from "../lib/cn";

// Carte : Konoha vu du ciel, une photo du vrai village en jeu. Les lieux et leur place dans
// l'image viennent de tools/decor-launcher ; les phrases, du lore (lib/content-data) ou de
// ce que montre la photo. Un lieu n'a de bouton que si une page du launcher en parle.

type Lieu = {
  id: string;
  nom: string;
  /** Place dans la photo, de 0 à 1. */
  x: number;
  y: number;
  phrase: string;
  lien?: { to: string; label: string };
};

const LIEUX: readonly Lieu[] = [
  {
    id: "mont",
    nom: "Mont des Hokage",
    x: 0.5082,
    y: 0.1165,
    phrase: "Un septième visage y trône désormais.",
    lien: { to: "/lore/konoha", label: "Lire l’histoire de Konoha" },
  },
  {
    id: "tour",
    nom: "Tour de l’Hokage",
    x: 0.5337,
    y: 0.3539,
    phrase: "Au pied du mont, face au village.",
    lien: { to: "/lore/konoha", label: "Lire l’histoire de Konoha" },
  },
  {
    id: "academie",
    nom: "Académie",
    x: 0.4099,
    y: 0.405,
    phrase: "Elle a doublé en taille et forme de nouveau des cohortes complètes.",
    lien: { to: "/lore/konoha", label: "Lire l’histoire de Konoha" },
  },
  { id: "halle", nom: "Halle et fontaine", x: 0.6307, y: 0.5043, phrase: "À deux pas du centre du village." },
  {
    id: "uchiha",
    nom: "Quartier Uchiha",
    x: 0.2325,
    y: 0.6503,
    phrase: "Reconstruit en partie, depuis le retour du clan.",
    lien: { to: "/lore/uchiha", label: "Lire l’histoire des Uchiha" },
  },
  { id: "arene", nom: "Arène", x: 0.3343, y: 0.8518, phrase: "Un grand cercle, au sud du village." },
];

/** La photo fait 1280 px de large ; ses 100 premiers passent sous le menu. */
const LARGEUR = 1280;
const HAUTEUR = 800;
const DECALAGE = 100;

export function Map() {
  const [choisi, setChoisi] = useState("tour");
  const lieu = LIEUX.find((l) => l.id === choisi) ?? LIEUX[0];
  return (
    <div className="lec-carte">
      <Plan photo="carteVillage" alt="Konoha vu du ciel" style={{ left: -DECALAGE, width: LARGEUR }} />
      <Voile />
      <h1 className="af-grand af-monte" data-titre-page>
        Carte
      </h1>
      <div role="group" aria-label="Lieux du village">
        {LIEUX.map((l) => (
          <button
            key={l.id}
            type="button"
            aria-pressed={l.id === choisi}
            className={cn("lec-lieu", l.id === choisi && "lec-lieu--ici")}
            style={{ left: l.x * LARGEUR - DECALAGE, top: l.y * HAUTEUR }}
            onClick={() => setChoisi(l.id)}
          >
            {l.nom}
          </button>
        ))}
      </div>
      <div className="lec-fiche-lieu" aria-live="polite">
        <h2>{lieu.nom}</h2>
        <p>{lieu.phrase}</p>
        {lieu.lien && (
          <Bouton variante="lien" icone={BookOpen} to={lieu.lien.to}>
            {lieu.lien.label}
          </Bouton>
        )}
      </div>
      <p className="lec-hors">
        <ArrowDown aria-hidden />
        Vers la Grande Porte
      </p>
    </div>
  );
}
