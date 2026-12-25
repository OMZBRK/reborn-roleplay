import { create } from "zustand";
import { estMac } from "../lib/plateforme";
import { invoke } from "../lib/tauri";

// Mac : le launcher doit être rangé dans le dossier Applications. Ouvert
// depuis son fichier d'installation, ou depuis Téléchargements (macOS le fait
// alors tourner depuis une copie en lecture seule), il marche mais ne peut pas
// se remplacer : la mise à jour téléchargerait tout, puis échouerait.
//
// La commande Rust `launcher_emplacement` dit où il se trouve. Absente ou en
// échec : rien ne s'affiche, tout continue comme avant. Windows ne l'appelle
// jamais.

export type RaisonEmplacement = "dmg" | "translocation";

type Reponse = { ok: boolean; raison: RaisonEmplacement | null };

type EmplacementState = {
  /** Fenêtre « Déplace Reborn dans le dossier Applications » affichée. */
  ouvert: boolean;
  raison: RaisonEmplacement | null;
  /** `raison` : pourquoi le launcher est mal rangé (null = inconnue). */
  montrer: (raison: RaisonEmplacement | null) => void;
  fermer: () => void;
};

export const useEmplacementStore = create<EmplacementState>((set) => ({
  ouvert: false,
  raison: null,
  montrer: (raison) => set({ ouvert: true, raison }),
  fermer: () => set({ ouvert: false }),
}));

// L'emplacement ne change pas tant que le launcher tourne : une seule lecture.
let lecture: Promise<Reponse | null> | null = null;

/** L'emplacement, seulement s'il empêche la mise à jour ; null sinon. */
export async function mauvaisEmplacement(): Promise<Reponse | null> {
  if (!estMac) return null;
  lecture ??= invoke<Reponse>("launcher_emplacement").catch((e: unknown) => {
    console.warn("[mac] emplacement du launcher illisible :", e);
    return null;
  });
  const reponse = await lecture;
  return reponse?.ok === false ? reponse : null;
}
