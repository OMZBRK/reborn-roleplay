import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { useLocation, useNavigate } from "react-router";
import { revealItemInDir } from "@tauri-apps/plugin-opener";
import { Bouton, Etat, Modale } from "../affiches";
import { apostrophes, formatIpcError } from "../../lib/errors";
import { estMac, selonOs } from "../../lib/plateforme";
import { isTauri } from "../../lib/tauri";
import { openLogsPanel } from "../game-log/logs-panel-store";
import { useCrashStore, type GameCrashReport } from "../../stores/crash-store";
import { useLaunchStore } from "../../stores/launch-store";

type Props = {
  /** Optionnel : si on veut driver le state depuis le parent. Sinon le
   *  modal se branche tout seul sur useCrashStore. */
  report?: GameCrashReport | null;
  onClose?: () => void;
  onRelaunch?: () => void;
};

// Codes de sortie Windows frequents (valeur non signee 32 bits) et leur
// sens. La JVM les renvoie en negatif (-1073741819 = 0xC0000005).
const WINDOWS_EXIT_CODES: Record<number, string> = {
  0xc0000005:
    "accès mémoire refusé, le plus souvent à cause du pilote de la carte graphique (mets-le à jour)",
  0xc0000017: "mémoire insuffisante (ferme d’autres programmes ou baisse la RAM allouée au jeu)",
  0xc000001d: "instruction non prise en charge par le processeur (mod ou Java incompatible)",
  0xc00000fd: "dépassement de pile (stack overflow) dans le jeu ou un mod",
  0xc0000142: "Java n’a pas pu démarrer (bibliothèque bloquée par l’antivirus ?)",
  0xc000013a: "Minecraft a été fermé de force (Ctrl+C ou fermeture de la session Windows)",
  0xc0000409: "arrêt critique de Java, souvent lié au pilote graphique ou à l’antivirus",
  0xcfffffff: "arrêt forcé, Minecraft ne répondait plus et a été fermé",
};

// Codes de sortie sur Mac : 128 + le numéro du signal qui a fermé Java
// (src-tauri/src/launcher/game.rs), convention des terminaux.
const MAC_EXIT_CODES: Record<number, string> = {
  132: "instruction non prise en charge par le processeur (mod ou Java incompatible)",
  133: "arrêt critique de Java, souvent un mod ou le pilote graphique (mets macOS à jour)",
  134: "arrêt critique de Java, souvent un mod ou le pilote graphique (mets macOS à jour)",
  137: "macOS a fermé le jeu de force : mémoire saturée, ou « Forcer à quitter »",
  138: "accès mémoire refusé, le plus souvent un mod ou le pilote graphique (mets macOS à jour)",
  139: "accès mémoire refusé, le plus souvent un mod ou le pilote graphique (mets macOS à jour)",
  143: "Minecraft a été fermé par macOS ou par le launcher",
};

/** Ligne « code de sortie » du rapport de crash, en clair.
 *  -1 est le code d'un crash Minecraft ordinaire : le jeu écrit son rapport
 *  puis appelle System.exit(-1). Windows le rend tel quel (-1), en non signé
 *  (4294967295) ou, tronqué à 8 bits, 255. */
function describeExitCode(code: number | null): string {
  if (code === null) {
    return "Code de sortie inconnu : le launcher n’a pas pu lire comment Minecraft s’est fermé.";
  }
  if (code === -1 || code === 255 || code === 0xffffffff) {
    return "Code de sortie -1 : plantage signalé par Minecraft.";
  }
  if (code === 0) return "Minecraft s’est fermé normalement (code 0).";
  if (code === 1) return "Minecraft s’est arrêté sur une erreur (code 1).";
  if (estMac) {
    const signal = MAC_EXIT_CODES[code];
    return signal ? `Code de sortie ${code} : ${signal}.` : `Code de sortie ${code}.`;
  }
  const unsigned = code >>> 0;
  const hex = `0x${unsigned.toString(16).toUpperCase()}`;
  const known = WINDOWS_EXIT_CODES[unsigned];
  if (known) return `Code de sortie ${hex} (${code}) : ${known}.`;
  // Codes NTSTATUS (0xC…) : la forme hexadécimale est celle qu'on trouve
  // en ligne ; les petits codes restent en décimal.
  return unsigned > 0xffff ? `Code de sortie ${hex} (${code}).` : `Code de sortie ${code}.`;
}

// Rapport de crash post-partie. Le modal reste ouvert jusqu'a une action
// (Relancer, croix, Echap) : le crash peut etre serieux, on veut qu'il soit
// vu. La fin du journal (~100 lignes, stdout + stderr) s'affiche tout de
// suite ; « Ouvrir le journal » ouvre le panneau complet (filtres,
// recherche, export) au-dessus du modal, « Afficher le fichier » montre le
// journal ecrit sur disque (logs/last-crash.log) dans l'Explorateur.
export function GameCrashModal({ report: reportProp, onClose, onRelaunch }: Props) {
  const reportFromStore = useCrashStore((s) => s.report);
  const closeFromStore = useCrashStore((s) => s.close);

  const requestRelaunch = useLaunchStore((s) => s.requestRelaunch);

  const report = reportProp !== undefined ? reportProp : reportFromStore;
  const handleClose = onClose ?? closeFromStore;

  // Relaunch : si le parent fournit onRelaunch on l'utilise, sinon ferme le
  // modal puis demande a PlayButton de rejouer son lancement (verification
  // des fichiers + phases) via le nonce ; PlayButton attend la fin de la
  // verification en cours si besoin et consomme la demande une seule fois.
  // Le bouton Jouer ne vit que sur l'accueil : on y ramene le joueur si le
  // crash l'a surpris sur une autre page, sinon la demande attendrait sa
  // prochaine visite de l'accueil et le jeu partirait alors tout seul.
  const navigate = useNavigate();
  const { pathname } = useLocation();
  const handleRelaunch =
    onRelaunch ??
    (() => {
      handleClose();
      if (pathname !== "/home") navigate("/home");
      requestRelaunch();
    });

  const [copied, setCopied] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);

  const reportKey = report ? `${report.exitCode}-${report.logPath}-${report.summary}` : null;
  useEffect(() => {
    setCopied(false);
    setActionError(null);
  }, [reportKey]);

  const logText = report?.stderrTail ?? null;
  const logPath = report?.logPath ?? null;

  // L'extrait s'ouvre sur sa fin : la pile, le rapport et « Game crashed! »
  // sont en bas, le haut n'est que du tchat et des avertissements anodins.
  const preRef = useRef<HTMLPreElement>(null);
  useLayoutEffect(() => {
    if (preRef.current) preRef.current.scrollTop = preRef.current.scrollHeight;
  }, [logText]);

  if (!report) return null;

  async function copyLog() {
    const text = logText ?? logPath;
    if (!text) return;
    try {
      await navigator.clipboard.writeText(text);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1800);
    } catch (err) {
      setActionError(formatIpcError(err, "Copie dans le presse-papiers impossible"));
    }
  }

  async function revealLog() {
    if (!logPath) return;
    setActionError(null);
    try {
      await revealItemInDir(logPath);
    } catch (err) {
      setActionError(formatIpcError(err, `Ouverture du dossier de ${logPath} impossible`));
    }
  }

  return (
    <Modale
      ouverte
      onFermer={handleClose}
      titre="Le jeu a planté"
      className="af-modale--plantage"
      actions={
        <>
          <Bouton variante="lien" onClick={() => void copyLog()} disabled={!logText && !logPath}>
            {copied ? "Copié" : "Copier la fin du journal"}
          </Bouton>
          <Bouton onClick={openLogsPanel}>Ouvrir le journal</Bouton>
          <Bouton variante="petit" data-premier onClick={handleRelaunch}>
            Relancer
          </Bouton>
        </>
      }
    >
      {/* pre-line : message et conseil arrivent sur deux lignes (CrashStub) ;
          break-words : un nom de classe Java sans espace ne déborde pas. */}
      <p className="whitespace-pre-line break-words text-foreground">{apostrophes(report.summary)}</p>
      {report.details && <p className="af-petit mt-2 break-words">{apostrophes(report.details)}</p>}
      <p className="af-petit mt-2">{describeExitCode(report.exitCode)}</p>

      {report.suspectedMod && (
        <>
          <p className="af-intertitre">Mod suspect</p>
          <p className="truncate text-foreground" title={report.suspectedMod.filename}>
            {report.suspectedMod.filename}
          </p>
          <p className="af-petit line-clamp-2">{report.suspectedMod.reason}</p>
        </>
      )}

      <p className="af-intertitre">Dernières lignes du journal</p>
      {logText ? (
        <pre ref={preRef} className="af-extrait af-defile" tabIndex={0}>
          {logText}
        </pre>
      ) : (
        <p>
          Le jeu n’a rien écrit avant de se fermer. Si ça se reproduit, vérifie que{" "}
          {selonOs(
            "l’antivirus ne bloque pas Java",
            "macOS n’a pas bloqué Java (Réglages Système, Confidentialité et sécurité)",
          )}
          , puis ouvre un ticket.
        </p>
      )}
      {logPath && (
        <div className="mt-2 flex items-start gap-3">
          <p className="af-petit min-w-0 flex-1 break-all">{logPath}</p>
          {isTauri && (
            <Bouton
              variante="lien"
              className="af-petit flex-none"
              onClick={() => void revealLog()}
              title={`Afficher le fichier du journal dans ${selonOs("l’Explorateur", "le Finder")}, pour le joindre à un ticket`}
            >
              Afficher le fichier
            </Bouton>
          )}
        </div>
      )}
      {actionError && (
        <Etat ton="erreur" className="mt-3">
          {actionError}
        </Etat>
      )}
    </Modale>
  );
}
