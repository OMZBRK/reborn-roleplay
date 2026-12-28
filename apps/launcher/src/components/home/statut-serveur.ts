import { useEffect } from "react";
import { create } from "zustand";
import { fetchServerStatus, type ServerStatus } from "../../lib/content";
import { formatIpcError } from "../../lib/errors";
import { startPolling, type PollingHandle } from "../../hooks/use-polling";

// Statut réel du serveur (/v1/server/status, ping Minecraft côté API), relu toutes les
// 20 s et en pause pendant une partie. Un seul sondage pour le bouton et la scène.

const SONDAGE_MS = 20_000;

type EtatServeur = {
  statut: ServerStatus | null;
  /** L'API n'a pas répondu : cause complète. Le serveur, lui, tourne peut-être. */
  erreur: string | null;
  /** Le serveur ne répond pas : une première lecture, ou deux de suite s'il répondait avant. */
  ferme: boolean;
};

const useStatutStore = create<EtatServeur>(() => ({ statut: null, erreur: null, ferme: false }));

let abonnes = 0;
let sondage: PollingHandle | null = null;

async function lire(signal: AbortSignal) {
  try {
    const statut = await fetchServerStatus();
    if (signal.aborted) return;
    if (!statut) {
      useStatutStore.setState({ erreur: "Statut du serveur indisponible hors du launcher.", ferme: false });
      return;
    }
    useStatutStore.setState((avant) => ({
      statut,
      erreur: null,
      ferme: !statut.online && (!avant.statut || !avant.statut.online),
    }));
  } catch (err) {
    if (signal.aborted) return;
    useStatutStore.setState({ erreur: formatIpcError(err, "Statut du serveur indisponible"), ferme: false });
  }
}

export function useStatutServeur(): EtatServeur {
  useEffect(() => {
    abonnes += 1;
    if (abonnes === 1) sondage = startPolling(lire, SONDAGE_MS);
    return () => {
      abonnes -= 1;
      if (abonnes === 0) {
        sondage?.stop();
        sondage = null;
      }
    };
  }, []);
  return useStatutStore();
}
