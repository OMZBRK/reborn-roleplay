import { create } from "zustand";

// Store partage entre UpdateChecker (qui poll tauri-plugin-updater), le menu
// (carre rouge sur l'embleme quand une update est dispo) et la cloche.
// Le UpdateChecker reste seul responsable du flow technique (check,
// download, install, relaunch) — ce store ne fait que diffuser le flag.
//
// Le flag `ignored` est positionne quand l'utilisateur clique "Plus tard"
// dans la toast actuelle (ou Ignore-cette-version au CHANTIER B). Tant
// qu'ignored est vrai, la pulse reste visible — c'est le rappel doux
// (vs la modale bloquante).
type UpdateState = {
  available: boolean;
  ignored: boolean;
  setAvailable: (v: boolean) => void;
  setIgnored: (v: boolean) => void;
  /** Incremente pour demander a useUpdater de rouvrir la modale malgre un
   *  "Plus tard"/"Ignorer" (clic sur le logo qui pulse). */
  openNonce: number;
  requestOpen: () => void;
};

export const useUpdateStore = create<UpdateState>((set) => ({
  available: false,
  ignored: false,
  setAvailable: (available) => set({ available }),
  setIgnored: (ignored) => set({ ignored }),
  openNonce: 0,
  requestOpen: () => set((s) => ({ openNonce: s.openNonce + 1 })),
}));
