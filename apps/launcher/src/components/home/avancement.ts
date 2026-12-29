import { useEffect, useRef, useState } from "react";
import type { DownloadProgress, LaunchProgress } from "../../lib/launcher";
import { useGameStore } from "../../stores/game-store";
import { useLaunchStore } from "../../stores/launch-store";

// L'avancement réel, partagé par la jauge du bouton et le grand REBORN de l'accueil :
// les deux montrent toujours la même valeur.

/** Téléchargement des mods, de 0 à 1 (octets reçus). */
export const partTelechargement = (p: DownloadProgress | null): number =>
  p ? Math.min(1, p.bytesDownloaded / Math.max(p.bytesTotal, 1)) : 0;

/**
 * Part de chaque étape dans la barre, en gros d'après ce qu'elle télécharge à la première
 * installation : Java 106 Mo, version, bibliothèques 129 Mo, ressources 488 Mo, Fabric 2 Mo,
 * démarrage. À parts égales, la barre filait sur Java puis restait douze secondes sur chaque
 * pour cent des ressources (à 20 Mbit/s).
 */
const POIDS = [14, 2, 17, 62, 2, 3];
const poids = (etapes: number) => POIDS.slice(0, etapes).reduce((somme, p) => somme + p, 0);

/**
 * Préparation du lancement, de 0 à 1. Les étapes qui téléchargent comptent leurs octets ;
 * elles s'annoncent d'abord avec current = 0 sans total (game.rs), ce qui vaut 0 (à mi-étape,
 * la barre reculait au premier vrai relevé). Les autres comptent à mi-parcours tant qu'elles
 * tournent. « Préparer le jeu » n'a que les cinq premières étapes.
 */
export function partLancement(l: LaunchProgress | null): number {
  if (!l) return 0;
  const sous = l.total ? Math.min(1, (l.current ?? 0) / l.total) : l.current != null ? 0 : 0.5;
  const avant = poids(l.step - 1);
  return Math.min(1, (avant + (poids(l.step) - avant) * sous) / poids(l.totalSteps));
}

/** Où en est la mise à jour ou la préparation, de 0 à 1 ; null quand rien n'avance. */
export function useAvancement(): number | null {
  const enPartie = useGameStore((s) => s.running);
  return useLaunchStore((s) => {
    if (s.demoProgress != null) return s.demoProgress;
    if (s.phase === "downloading") return partTelechargement(s.downloadProgress);
    if (s.phase === "launching" && !enPartie) return partLancement(s.launchProgress);
    return null;
  });
}

const RELEVE_MS = 500;
const FENETRE_MS = 3_000;

/** Débit du téléchargement en octets par seconde, sur les trois dernières secondes ; null s'il n'est pas connu. */
export function useDebit(actif: boolean): number | null {
  const [debit, setDebit] = useState<number | null>(null);
  const releves = useRef<{ t: number; octets: number }[]>([]);

  useEffect(() => {
    releves.current = [];
    setDebit(null);
    if (!actif) return;
    const id = window.setInterval(() => {
      const p = useLaunchStore.getState().downloadProgress;
      if (!p) return;
      const t = performance.now();
      const r = releves.current.filter((x) => t - x.t <= FENETRE_MS && x.octets <= p.bytesDownloaded);
      r.push({ t, octets: p.bytesDownloaded });
      releves.current = r;
      const duree = t - r[0].t;
      const recus = p.bytesDownloaded - r[0].octets;
      setDebit(duree >= RELEVE_MS && recus > 0 ? (recus / duree) * 1000 : null);
    }, RELEVE_MS);
    return () => window.clearInterval(id);
  }, [actif]);

  return debit;
}
