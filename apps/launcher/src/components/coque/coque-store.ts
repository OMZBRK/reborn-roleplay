import { create } from "zustand";

/** Ce qui flotte au-dessus de la page : un seul à la fois. */
export type Volet = "plus" | "profil" | "cloche";

type EtatCoque = {
  volet: Volet | null;
  basculer: (v: Volet) => void;
  /** Ferme ce volet ; ne touche pas à un autre qui viendrait de s'ouvrir. */
  fermer: (v?: Volet) => void;
};

export const useCoque = create<EtatCoque>((set) => ({
  volet: null,
  basculer: (v) => set((s) => ({ volet: s.volet === v ? null : v })),
  fermer: (v) => set((s) => (v === undefined || s.volet === v ? { volet: null } : s)),
}));
