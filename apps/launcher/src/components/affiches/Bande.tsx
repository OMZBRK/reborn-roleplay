import { Mascotte, type LumiereMascotte, type PoseMascotte } from "../Mascotte";
import { Plan } from "./Scene";
import type { NomPhoto } from "./images";

const PHOTO = {
  reglement: ["bandeReglement", "bandeReglementDevant"],
  lore: ["bandeLore", "bandeLoreDevant"],
  patch: ["bandePatch", "bandePatchDevant"],
} as const satisfies Record<string, readonly [NomPhoto, NomPhoto]>;

export type PhotoBande = keyof typeof PHOTO;

type Props = {
  /** Le nom de la page, écrit en capitales par le style. */
  titre: string;
  photo: PhotoBande;
  /** Mascotte animée, à droite de la bande. */
  mascotte?: PoseMascotte;
  lumiere?: LumiereMascotte;
};

/** Haut d'une page à lire : photo de 200 px, le titre passe derrière le premier plan. */
export function Bande({ titre, photo, mascotte, lumiere = "couchant" }: Props) {
  const [fond, devant] = PHOTO[photo];
  return (
    <header className="af-bande">
      <Plan photo={fond} />
      <h1 className="af-grand" data-titre-page="bande">
        {titre}
      </h1>
      <Plan photo={devant} />
      {mascotte && <Mascotte pose={mascotte} lumiere={lumiere} />}
    </header>
  );
}
