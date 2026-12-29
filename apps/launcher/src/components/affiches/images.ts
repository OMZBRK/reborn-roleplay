// Les images du style « Affiches » (src/assets/affiches). Deux tailles par photo :
// celle de l'écran, et une version nette (_2x) pour les écrans à 150 ou 200 %.
// Ce module ne porte que des adresses : une image n'est chargée que par la page
// qui la montre.

import accueilCiel from "../../assets/affiches/accueil_ciel.webp";
import accueilCiel2 from "../../assets/affiches/accueil_ciel_2x.webp";
import accueilDevant from "../../assets/affiches/accueil_devant.webp";
import accueilDevant2 from "../../assets/affiches/accueil_devant_2x.webp";
import bandeLore from "../../assets/affiches/bande_lore.webp";
import bandeLore2 from "../../assets/affiches/bande_lore_2x.webp";
import bandeLoreDevant from "../../assets/affiches/bande_lore_devant.webp";
import bandeLoreDevant2 from "../../assets/affiches/bande_lore_devant_2x.webp";
import bandePatch from "../../assets/affiches/bande_patch.webp";
import bandePatch2 from "../../assets/affiches/bande_patch_2x.webp";
import bandePatchDevant from "../../assets/affiches/bande_patch_devant.webp";
import bandePatchDevant2 from "../../assets/affiches/bande_patch_devant_2x.webp";
import bandeReglement from "../../assets/affiches/bande_reglement.webp";
import bandeReglement2 from "../../assets/affiches/bande_reglement_2x.webp";
import bandeReglementDevant from "../../assets/affiches/bande_reglement_devant.webp";
import bandeReglementDevant2 from "../../assets/affiches/bande_reglement_devant_2x.webp";
import candidatCiel from "../../assets/affiches/candidat_ciel.webp";
import candidatCiel2 from "../../assets/affiches/candidat_ciel_2x.webp";
import candidatDevant from "../../assets/affiches/candidat_devant.webp";
import candidatDevant2 from "../../assets/affiches/candidat_devant_2x.webp";
import carteVillage from "../../assets/affiches/carte_village.webp";
import carteVillage2 from "../../assets/affiches/carte_village_2x.webp";
import embleme from "../../assets/affiches/embleme.webp";
import embleme2 from "../../assets/affiches/embleme_grand.webp";
import fermeCiel from "../../assets/affiches/ferme_ciel.webp";
import fermeCiel2 from "../../assets/affiches/ferme_ciel_2x.webp";
import fermeDevant from "../../assets/affiches/ferme_devant.webp";
import fermeDevant2 from "../../assets/affiches/ferme_devant_2x.webp";
import piedArene from "../../assets/affiches/pied_arene.webp";
import piedPorte from "../../assets/affiches/pied_porte.webp";
import piedTour from "../../assets/affiches/pied_tour.webp";
import rbcoin from "../../assets/affiches/rbcoin.png";
import sceneBoutique from "../../assets/affiches/scene_boutique.webp";
import sceneBoutique2 from "../../assets/affiches/scene_boutique_2x.webp";
import sceneBoutiqueDevant from "../../assets/affiches/scene_boutique_devant.webp";
import sceneBoutiqueDevant2 from "../../assets/affiches/scene_boutique_devant_2x.webp";
import scenePersonnages from "../../assets/affiches/scene_personnages.webp";
import scenePersonnages2 from "../../assets/affiches/scene_personnages_2x.webp";

/** Une image, sa version nette, et sa taille à l'écran en px CSS. */
type Fichier = { src: string; net: string; largeur: number; hauteur: number };

const f = (src: string, net: string, largeur: number, hauteur: number): Fichier => ({ src, net, largeur, hauteur });

/** Photos à empiler avec <Plan>. « devant » : le premier plan détouré, à poser par-dessus le titre. */
export const PHOTOS = {
  /** Accueil : l'arène de Konoha au couchant. */
  accueilCiel: f(accueilCiel, accueilCiel2, 1280, 800),
  accueilDevant: f(accueilDevant, accueilDevant2, 1280, 800),
  /** Accueil, serveur fermé : la même arène, la nuit. */
  fermeCiel: f(fermeCiel, fermeCiel2, 1280, 800),
  fermeDevant: f(fermeDevant, fermeDevant2, 1280, 800),
  /** Accueil du candidat et connexion : la Grande Porte, la nuit. */
  candidatCiel: f(candidatCiel, candidatCiel2, 1280, 800),
  candidatDevant: f(candidatDevant, candidatDevant2, 1280, 800),
  /** Carte : Konoha vu du ciel. */
  carteVillage: f(carteVillage, carteVillage2, 1280, 800),
  /** Boutique : dessinée pour 1080 de large, étirée à la page (--af-page). */
  sceneBoutique: f(sceneBoutique, sceneBoutique2, 1080, 800),
  sceneBoutiqueDevant: f(sceneBoutiqueDevant, sceneBoutiqueDevant2, 1080, 210),
  /** Personnages : dessinée pour 1080 de large, étirée à la page (--af-page). */
  scenePersonnages: f(scenePersonnages, scenePersonnages2, 1080, 800),
  /** Bandes de 200 px des pages à lire : passer par <Bande>. */
  bandeLore: f(bandeLore, bandeLore2, 1080, 200),
  bandeLoreDevant: f(bandeLoreDevant, bandeLoreDevant2, 1080, 200),
  bandePatch: f(bandePatch, bandePatch2, 1080, 200),
  bandePatchDevant: f(bandePatchDevant, bandePatchDevant2, 1080, 200),
  bandeReglement: f(bandeReglement, bandeReglement2, 1080, 200),
  bandeReglementDevant: f(bandeReglementDevant, bandeReglementDevant2, 1080, 200),
} as const;

export type NomPhoto = keyof typeof PHOTOS;

/** Décors sombres du bas des pages de travail : passer par <PageTravail pied="…">. */
export const PIEDS = { arene: piedArene, tour: piedTour, porte: piedPorte } as const;
export type NomPied = keyof typeof PIEDS;

/** L'emblème Reborn : 104 px, et 320 px pour les écrans fins ou en grand. */
export const EMBLEME = { src: embleme, net: embleme2 };

/** La pièce RBCoin, en pixels : à afficher avec `image-rendering: pixelated`. */
export const RBCOIN = rbcoin;
