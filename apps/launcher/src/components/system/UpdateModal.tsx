import { useEffect, useRef, useState } from "react";
import { ArrowRight, ChevronDown, RefreshCw } from "lucide-react";
import { getVersion } from "@tauri-apps/api/app";
import type { Update } from "@tauri-apps/plugin-updater";
import { Bouton, Modale } from "../affiches";
import type { UpdaterState } from "../../hooks/use-updater";
import { cn } from "../../lib/cn";
import { isTauri } from "../../lib/tauri";
import { formatIpcError } from "../../lib/errors";

type Props = {
  state: UpdaterState;
  onInstall: () => void;
  onPostpone: () => void;
  onIgnoreVersion: () => void;
};

// Fenêtre de mise à jour du launcher. Ses boutons et sa jauge occupent la même place
// (.af-maj-action, hauteur fixe) et son texte tient sur deux lignes : elle ne change pas de taille en passant de « prête » à
// « télécharge » puis « installe ». L'échec s'affiche en entier : sur Mac, la consigne y
// est la seule issue (dossier Applications, mot de passe).
//
// L'emblème du menu garde son carré rouge après « Plus tard » (setIgnored(true) côté hook) :
// un clic dessus rouvre cette fenêtre.
export function UpdateModal({
  state,
  onInstall,
  onPostpone,
  onIgnoreVersion,
}: Props) {
  const currentVersion = useCurrentLauncherVersion();
  // L'etat "error" ne porte plus l'update : on garde la derniere vue pour que
  // la carte des versions reste en place.
  const lastUpdate = useRef<Update | null>(null);
  if (state.kind !== "idle" && state.kind !== "error") {
    lastUpdate.current = state.update;
  }

  if (state.kind === "idle") return null;

  const isError = state.kind === "error";
  const isDownloading = state.kind === "downloading";
  const isInstalling = state.kind === "installing";
  const dismissable = state.kind === "available";
  const update = lastUpdate.current;

  const title =
    state.kind === "available"
      ? "Mise à jour disponible"
      : isDownloading
        ? "Téléchargement…"
        : isInstalling
          ? "Installation…"
          : "Échec de la mise à jour";

  // Erreur : message reel du plugin updater, mis en forme (jamais vide).
  const bannerText = isError
    ? formatIpcError(state.message)
    : isDownloading
      ? "La mise à jour s’installera dès la fin du téléchargement."
      : isInstalling
        ? "Le launcher va redémarrer automatiquement. Ne ferme pas Reborn."
        : "Une nouvelle version du launcher est prête, il redémarre tout seul après.";

  const percent = isDownloading
    ? Math.round(state.progress * 100)
    : isInstalling
      ? 100
      : 0;

  return (
    <Modale
      ouverte
      onFermer={dismissable ? onPostpone : undefined}
      titre={title}
      actions={
        <div className="af-maj-action">
          {(state.kind === "available" || isError) && (
            <div className="af-actions justify-end">
              <Bouton variante="lien" onClick={isError ? onIgnoreVersion : onPostpone}>
                {isError ? "Ignorer cette version" : "Plus tard"}
              </Bouton>
              <Bouton variante="petit" icone={isError ? RefreshCw : undefined} onClick={onInstall}>
                {isError ? "Réessayer" : "Installer"}
              </Bouton>
            </div>
          )}
          {(isDownloading || isInstalling) && (
            <>
              <div className="af-jauge" role="progressbar" aria-label={title} aria-valuemin={0} aria-valuemax={100} aria-valuenow={percent}>
                <i style={{ transform: `scaleX(${percent / 100})` }} />
              </div>
              <div className="af-ligne-jauge">
                {isDownloading ? (
                  <>
                    <span>{percent} %</span>
                    {state.total > 0 && (
                      <span>
                        {formatBytes(state.downloaded)} sur {formatBytes(state.total)}
                      </span>
                    )}
                  </>
                ) : (
                  <span>Vérification et installation des fichiers…</span>
                )}
              </div>
            </>
          )}
        </div>
      }
    >
      <p role={isError ? "alert" : "status"} className={cn("af-maj-texte", isError && "text-danger")}>
        {bannerText}
      </p>
      <div className="af-versions">
        <div>
          Ta version
          <b>{currentVersion ?? "inconnue"}</b>
        </div>
        <ArrowRight aria-hidden />
        <div>
          La nouvelle
          <b>{update?.version ?? "inconnue"}</b>
        </div>
      </div>
      {update?.body && (
        <details className="af-maj-notes">
          <summary>
            Ce qui change
            <ChevronDown aria-hidden />
          </summary>
          <p className="af-defile">{update.body}</p>
        </details>
      )}
    </Modale>
  );
}

function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} o`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1).replace(".", ",")} Ko`;
  return `${(bytes / (1024 * 1024)).toFixed(1).replace(".", ",")} Mo`;
}

// Hook utilitaire : recupere la version du launcher (Cargo.toml ->
// tauri.conf.json -> package.json, synchronisees au release). En mode
// browser (vite dev hors Tauri) renvoie null pour eviter le crash sur
// getVersion(). Le composant affiche alors « inconnue ».
function useCurrentLauncherVersion(): string | null {
  const [version, setVersion] = useState<string | null>(null);
  useEffect(() => {
    if (!isTauri) return;
    let cancelled = false;
    void getVersion().then((v) => {
      if (!cancelled) setVersion(v);
    });
    return () => {
      cancelled = true;
    };
  }, []);
  return version;
}
