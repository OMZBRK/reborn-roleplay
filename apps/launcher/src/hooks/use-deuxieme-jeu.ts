import { useEffect, useState } from "react";
import { isStaffRole, useAuthStore } from "../stores/auth-store";
import { launchSecondInstance } from "../lib/launcher";
import { formatIpcError } from "../lib/errors";
import type { SavedAccount } from "../lib/types";

// « Deuxième jeu » : une seconde fenêtre de jeu, avec un autre compte enregistré.
// Réservé à l'équipe, pour essayer à deux. Même logique partout où il est proposé
// (tiroir « Plus », accueil) ; le launcher revérifie de son côté (SameAccount).

export type DeuxiemeJeu = {
  /** Faux pour un joueur : ne rien afficher. */
  permis: boolean;
  /** Comptes enregistrés, sans celui qui est connecté. */
  comptes: SavedAccount[];
  /** Identifiant du compte en train d'être lancé. */
  enCours: string | null;
  fait: string | null;
  erreur: string | null;
  /** Vrai si le jeu est parti. */
  lancer: (compte: SavedAccount) => Promise<boolean>;
};

// Un même compte stocké avec un autre format d'UUID passerait pour un second : le lancer
// deux fois donne « Invalid session » chez Mojang.
const memeForme = (uuid: string) => uuid.replace(/-/g, "").toLowerCase();

export function useDeuxiemeJeu(): DeuxiemeJeu {
  const user = useAuthStore((s) => s.user);
  const enregistres = useAuthStore((s) => s.savedAccounts);
  const charger = useAuthStore((s) => s.loadSavedAccounts);
  const [enCours, setEnCours] = useState<string | null>(null);
  const [fait, setFait] = useState<string | null>(null);
  const [erreur, setErreur] = useState<string | null>(null);

  const permis = !!user && isStaffRole(user.role);

  // La page de connexion remplit la liste, mais on peut arriver ici sans l'avoir vue.
  useEffect(() => {
    if (permis && enregistres.length === 0) void charger();
  }, [permis, enregistres.length, charger]);

  async function lancer(compte: SavedAccount): Promise<boolean> {
    setEnCours(compte.minecraftUuid);
    setErreur(null);
    setFait(null);
    try {
      const r = await launchSecondInstance(compte.minecraftUuid);
      setFait(
        r
          ? `Deuxième jeu lancé avec ${compte.pseudo} (processus ${r.pid}).`
          : `Deuxième jeu demandé avec ${compte.pseudo}.`,
      );
      return true;
    } catch (e) {
      setErreur(formatIpcError(e, `Lancement du deuxième jeu (${compte.pseudo}) impossible`));
      return false;
    } finally {
      setEnCours(null);
    }
  }

  return {
    permis,
    comptes: permis ? enregistres.filter((c) => memeForme(c.minecraftUuid) !== memeForme(user.minecraftUuid)) : [],
    enCours,
    fait,
    erreur,
    lancer,
  };
}
