import { create } from "zustand";
import { createJSONStorage, persist } from "zustand/middleware";
import type { TicketCategory } from "../lib/content";
import { useAuthStore } from "./auth-store";

// Ce que la page Tickets garde quand on la quitte :
//   - le formulaire « Nouveau ticket » et la réponse en cours de chaque ticket : un tour par
//     une autre page, le bouton précédent ou un autre ticket n'effacent rien. Un envoi parti
//     continue, et son résultat attend le retour du joueur ;
//   - les tickets avec une réponse pas encore lue. L'API n'a qu'une date de lecture pour tout
//     le compte : ouvrir un ticket les dirait tous lus.
// Les textes restent en mémoire, pour ce compte et cette session ; seuls les identifiants des
// tickets à lire vont sur le disque.

/** Une image jointe à une réponse. `url` arrive à la fin de son envoi, qui bloque celui du message. */
export type PieceEnvoyee = {
  id: string;
  name: string;
  size: number;
  url?: string;
  uploading?: boolean;
};

export type Reponse = {
  texte: string;
  pieces: PieceEnvoyee[];
  envoi: boolean;
  erreur: string | null;
};

export const REPONSE_VIDE: Reponse = { texte: "", pieces: [], envoi: false, erreur: null };

export type Formulaire = {
  categorie: TicketCategory;
  titre: string;
  message: string;
  images: File[];
  envoi: boolean;
  erreur: string | null;
  /** Les champs incomplets ne se plaignent qu'après un premier essai d'envoi. */
  essaye: boolean;
};

const FORMULAIRE_VIDE: Formulaire = {
  categorie: "OTHER",
  titre: "",
  message: "",
  images: [],
  envoi: false,
  erreur: null,
  essaye: false,
};

type TicketsState = {
  formulaire: Formulaire;
  reponses: Record<string, Reponse>;
  /** Échec d'envoi des images d'un ticket tout juste créé : sa conversation l'affiche. */
  avis: Record<string, string>;
  /** Tickets dont la dernière réponse du staff n'a pas été lue. */
  aLire: string[];

  majFormulaire: (maj: Partial<Formulaire> | ((f: Formulaire) => Partial<Formulaire>)) => void;
  viderFormulaire: () => void;
  majReponse: (id: string, maj: (r: Reponse) => Reponse) => void;
  setAvis: (id: string, avis: string | null) => void;
  signalerALire: (ids: string[]) => void;
  marquerLu: (id: string) => void;
  /** Ticket supprimé : plus rien à garder pour lui. */
  oublier: (id: string) => void;
};

function sans<T>(table: Record<string, T>, id: string): Record<string, T> {
  const { [id]: _, ...reste } = table;
  return reste;
}

export const useTicketsStore = create<TicketsState>()(
  persist(
    (set) => ({
      formulaire: FORMULAIRE_VIDE,
      reponses: {},
      avis: {},
      aLire: [],
      majFormulaire: (maj) =>
        set((s) => ({ formulaire: { ...s.formulaire, ...(typeof maj === "function" ? maj(s.formulaire) : maj) } })),
      viderFormulaire: () => set({ formulaire: FORMULAIRE_VIDE }),
      majReponse: (id, maj) => set((s) => ({ reponses: { ...s.reponses, [id]: maj(s.reponses[id] ?? REPONSE_VIDE) } })),
      setAvis: (id, avis) => set((s) => ({ avis: avis === null ? sans(s.avis, id) : { ...s.avis, [id]: avis } })),
      signalerALire: (ids) =>
        set((s) => {
          const nouveaux = ids.filter((id) => !s.aLire.includes(id));
          return nouveaux.length > 0 ? { aLire: [...s.aLire, ...nouveaux] } : s;
        }),
      marquerLu: (id) => set((s) => (s.aLire.includes(id) ? { aLire: s.aLire.filter((x) => x !== id) } : s)),
      oublier: (id) =>
        set((s) => ({ reponses: sans(s.reponses, id), avis: sans(s.avis, id), aLire: s.aLire.filter((x) => x !== id) })),
    }),
    {
      name: "reborn:tickets",
      storage: createJSONStorage(() => localStorage),
      version: 1,
      partialize: (s) => ({ aLire: s.aLire }),
    },
  ),
);

// Un autre compte se connecte sur ce PC : il ne voit pas les textes du premier.
let compte = useAuthStore.getState().user?.id ?? null;
useAuthStore.subscribe(({ user }) => {
  if (!user || user.id === compte) return;
  if (compte) useTicketsStore.setState({ formulaire: FORMULAIRE_VIDE, reponses: {}, avis: {} });
  compte = user.id;
});
