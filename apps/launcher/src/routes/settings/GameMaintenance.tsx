import { useState } from "react";
import { Bouton, Etat, Rang } from "../../components/affiches";
import { InlineError } from "../../components/chat/ChatThread";
import { Confirmation } from "../../components/system/Confirmation";
import { useTauriEvent } from "../../hooks/use-tauri-event";
import { formatIpcError } from "../../lib/errors";
import { checkUpdate, cleanObsolete, reinstallAll, type CleanResult, type DownloadProgress } from "../../lib/launcher";
import { compte, poids } from "../../lib/moment";
import { useGameRunning } from "../../stores/game-store";
import { useLaunchStore } from "../../stores/launch-store";
import { repairGameFiles } from "./repair";

// Entretien des fichiers du jeu : vérifier, réparer, nettoyer, réinstaller.
// Tout est éteint pendant un lancement ou une partie : les jars sont
// verrouillés par la JVM et le backend refuserait de toute façon (kind
// `game_running`) ; la page le dit avant le clic.

/** Pourquoi l'entretien est indisponible, ou null. La vérification de
 *  l'accueil (« checking », quelques secondes au démarrage) n'est pas un
 *  lancement : on demande seulement de patienter. */
function useVerrou(): string | null {
  const running = useGameRunning();
  const phase = useLaunchStore((s) => s.phase);
  if (running || phase === "running") return "Le jeu est ouvert\u00a0: ferme-le pour toucher à ses fichiers.";
  if (phase === "downloading" || phase === "launching") {
    return "Le jeu se lance\u00a0: ferme-le une fois ouvert pour toucher à ses fichiers.";
  }
  if (phase === "checking") return "Vérification en cours\u00a0: encore quelques secondes.";
  return null;
}

export function Entretien() {
  const verrou = useVerrou();
  return (
    <>
      {verrou && <Etat className="out-note">{verrou}</Etat>}
      <Integrite verrou={verrou !== null} />
      <Nettoyage verrou={verrou !== null} />
      <Reinstallation verrou={verrou !== null} />
    </>
  );
}

type PropsVerrou = { verrou: boolean };

function TropAncien({ actuelle, requise }: { actuelle: string; requise: string }) {
  return (
    <Etat ton="erreur">
      Ton launcher ({actuelle}) est trop ancien, il faut la version {requise}{"\u00a0"}: redémarre-le pour le mettre à jour.
    </Etat>
  );
}

// ── Vérifier, réparer ──────────────────────────────────────────────

type VerifyState =
  | { kind: "idle" }
  | { kind: "checking" }
  | { kind: "ok" }
  | { kind: "needs"; count: number; bytes: number }
  | { kind: "outdated"; current: string; required: string }
  | { kind: "error"; message: string };

type RepairState =
  | { kind: "idle" }
  | { kind: "working"; progress: DownloadProgress | null }
  | { kind: "done"; files: number; fullVerify: boolean }
  | { kind: "outdated"; current: string; required: string }
  | { kind: "error"; message: string };

function Integrite({ verrou }: PropsVerrou) {
  const [verify, setVerify] = useState<VerifyState>({ kind: "idle" });
  const [repair, setRepair] = useState<RepairState>({ kind: "idle" });
  const working = verify.kind === "checking" || repair.kind === "working";

  // Progression du retéléchargement (émise par download_plan), seulement
  // pendant une réparation lancée d'ici.
  useTauriEvent(
    "manifest:progress",
    (p) => setRepair((r) => (r.kind === "working" ? { kind: "working", progress: p } : r)),
    repair.kind === "working",
  );

  async function runVerify() {
    if (working || verrou) return;
    setVerify({ kind: "checking" });
    setRepair({ kind: "idle" });
    try {
      const preview = await checkUpdate();
      if (preview?.launcherOutdated) {
        setVerify({ kind: "outdated", current: preview.launcherVersion, required: preview.minLauncherVersion });
      } else if (!preview || preview.plan.length === 0) {
        setVerify({ kind: "ok" });
      } else {
        setVerify({ kind: "needs", count: preview.plan.length, bytes: preview.bytesTotal });
      }
    } catch (err) {
      setVerify({ kind: "error", message: formatIpcError(err, "Vérification impossible") });
    }
  }

  async function runRepair() {
    if (working || verrou) return;
    setRepair({ kind: "working", progress: null });
    setVerify({ kind: "idle" });
    try {
      const { status, fullVerify } = await repairGameFiles();
      if (status?.kind === "launcher_outdated") {
        setRepair({ kind: "outdated", current: status.current, required: status.required });
      } else {
        setRepair({ kind: "done", files: status?.kind === "updated" ? status.filesDownloaded : 0, fullVerify });
      }
    } catch (err) {
      setRepair({ kind: "error", message: formatIpcError(err, "Réparation impossible") });
    }
  }

  return (
    <>
      <Rang
        nom="Vérifier les fichiers"
        explication="Cherche les fichiers manquants ou abîmés."
        suite={
          verify.kind === "ok" ? (
            <Etat ton="fait">Tous les fichiers sont là et intacts.</Etat>
          ) : verify.kind === "needs" ? (
            <Etat>
              {compte(verify.count, "fichier")} à réparer ({poids(verify.bytes)}).{" "}
              <Bouton variante="lien" disabled={verrou} onClick={() => void runRepair()}>
                Réparer maintenant
              </Bouton>
            </Etat>
          ) : verify.kind === "outdated" ? (
            <TropAncien actuelle={verify.current} requise={verify.required} />
          ) : (
            verify.kind === "error" && (
              <InlineError message={verify.message} onRetry={verrou ? undefined : () => void runVerify()} />
            )
          )
        }
      >
        <Bouton occupe={verify.kind === "checking"} disabled={working || verrou} onClick={() => void runVerify()}>
          Vérifier
        </Bouton>
      </Rang>
      <Rang
        nom="Réparer les fichiers du jeu"
        explication="Retélécharge ce qui manque ou ce qui est abîmé."
        suite={
          repair.kind === "working" ? (
            <Avancement progress={repair.progress} />
          ) : repair.kind === "done" ? (
            <Etat ton="fait">
              {repair.files > 0
                ? `${compte(repair.files, "fichier retéléchargé", "fichiers retéléchargés")}.`
                : "Les mods étaient déjà intacts."}
              {repair.fullVerify && " Java et Minecraft seront entièrement revérifiés au prochain lancement."}
            </Etat>
          ) : repair.kind === "outdated" ? (
            <TropAncien actuelle={repair.current} requise={repair.required} />
          ) : (
            repair.kind === "error" && (
              <InlineError message={repair.message} onRetry={verrou ? undefined : () => void runRepair()} />
            )
          )
        }
      >
        <Bouton occupe={repair.kind === "working"} disabled={working || verrou} onClick={() => void runRepair()}>
          Réparer
        </Bouton>
      </Rang>
    </>
  );
}

function Avancement({ progress }: { progress: DownloadProgress | null }) {
  if (!progress || progress.total === 0) return <Etat ton="attente">Analyse des fichiers…</Etat>;
  const part = progress.bytesTotal > 0 ? Math.min(1, progress.bytesDownloaded / progress.bytesTotal) : 0;
  return (
    <div role="status">
      <p className="af-ligne-jauge out-avancement">
        <span>
          {progress.completed} sur {compte(progress.total, "fichier")}
        </span>
        <span>
          {poids(progress.bytesDownloaded)} sur {poids(progress.bytesTotal)}
        </span>
      </p>
      <div className="af-jauge">
        <i style={{ transform: `scaleX(${part})` }} />
      </div>
    </div>
  );
}

// ── Nettoyer ───────────────────────────────────────────────────────

type CleanState =
  | { kind: "idle" }
  | { kind: "working" }
  | { kind: "done"; result: CleanResult }
  | { kind: "error"; message: string };

function Nettoyage({ verrou }: PropsVerrou) {
  const [cleaning, setCleaning] = useState<CleanState>({ kind: "idle" });

  async function runClean() {
    if (cleaning.kind === "working" || verrou) return;
    setCleaning({ kind: "working" });
    try {
      setCleaning({ kind: "done", result: (await cleanObsolete()) ?? { removed: [], freedMb: 0 } });
    } catch (err) {
      setCleaning({ kind: "error", message: formatIpcError(err, "Nettoyage impossible") });
    }
  }

  return (
    <Rang
      nom="Nettoyer"
      explication="Retire les anciennes versions, les caches et les rapports de crash."
      suite={
        cleaning.kind === "done" ? (
          <Etat ton="fait">
            {cleaning.result.removed.length === 0
              ? "Rien à nettoyer, c’est déjà propre."
              : `${compte(cleaning.result.removed.length, "élément retiré", "éléments retirés")}, ${poids(cleaning.result.freedMb * 1024 * 1024)} de libres en plus.`}
          </Etat>
        ) : (
          cleaning.kind === "error" && (
            <InlineError message={cleaning.message} onRetry={verrou ? undefined : () => void runClean()} />
          )
        )
      }
    >
      <Bouton occupe={cleaning.kind === "working"} disabled={verrou} onClick={() => void runClean()}>
        Nettoyer
      </Bouton>
    </Rang>
  );
}

// ── Réinstaller ────────────────────────────────────────────────────

function Reinstallation({ verrou }: PropsVerrou) {
  const [confirm, setConfirm] = useState(false);
  const [state, setState] = useState<"idle" | "working" | "done">("idle");
  const [error, setError] = useState<string | null>(null);

  async function runReinstall() {
    setConfirm(false);
    if (state === "working" || verrou) return;
    setState("working");
    setError(null);
    try {
      await reinstallAll();
      setState("done");
    } catch (err) {
      setError(formatIpcError(err, "Réinstallation impossible"));
      setState("idle");
    }
  }

  return (
    <Rang
      nom="Réinstaller tout"
      explication="Garde tes options, tes mondes et tes réglages Reborn."
      suite={
        error ? (
          <InlineError message={error} onDismiss={() => setError(null)} />
        ) : (
          state === "done" && <Etat ton="fait">Fichiers supprimés, tout sera retéléchargé au prochain lancement.</Etat>
        )
      }
    >
      <Bouton occupe={state === "working"} disabled={verrou || state === "done"} onClick={() => setConfirm(true)}>
        Réinstaller tout
      </Bouton>
      <Confirmation
        open={confirm}
        title={"Réinstaller tout\u00a0?"}
        bouton="Réinstaller"
        onCancel={() => setConfirm(false)}
        onConfirm={() => void runReinstall()}
      >
        Les mods, Minecraft et ses ressources seront supprimés, puis retéléchargés au prochain lancement.
      </Confirmation>
    </Rang>
  );
}
