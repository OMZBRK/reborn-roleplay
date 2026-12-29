import { useState } from "react";
import { Download, FolderOpen } from "lucide-react";
import { revealItemInDir } from "@tauri-apps/plugin-opener";
import { Bouton, Etat, Rang } from "../../components/affiches";
import { InlineError } from "../../components/chat/ChatThread";
import { openLogsPanel } from "../../components/game-log/logs-panel-store";
import { formatIpcError } from "../../lib/errors";
import { exportLogs } from "../../lib/logs";
import { compte } from "../../lib/moment";
import { EXPLORATEUR } from "../../lib/plateforme";
import { useGameRunning } from "../../stores/game-store";
import { useLogCounts, useLogsStore } from "../../stores/logs-store";
import { Copier } from "./Copier";

/** Résumé du journal (partie en cours ou dernière partie), ouverture et export à joindre à un ticket. */
export function JournalDuJeu() {
  const total = useLogsStore((s) => s.lines.length);
  const pret = useLogsStore((s) => s.pret);
  const counts = useLogCounts();
  const running = useGameRunning();
  const [exporting, setExporting] = useState(false);
  const [exported, setExported] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function runExport() {
    setExporting(true);
    setError(null);
    setExported(null);
    try {
      setExported((await exportLogs()) || null);
    } catch (err) {
      setError(formatIpcError(err, "Export du journal impossible"));
    } finally {
      setExporting(false);
    }
  }

  async function reveal(path: string) {
    setError(null);
    try {
      await revealItemInDir(path);
    } catch (err) {
      setError(formatIpcError(err, `Impossible d’afficher le fichier dans ${EXPLORATEUR}`));
    }
  }

  return (
    <Rang
      nom="Journal du jeu"
      explication={
        total === 0
          ? // Le temps de lire le tampon du Rust, une ligne vide plutôt qu'un faux « rien ».
            pret
            ? "Il se remplit dès que le jeu démarre."
            : "\u00a0"
          : `${running ? "Partie en cours" : "Dernière partie"}\u00a0: ${compte(total, "ligne")}, ${compte(counts.error, "erreur")}, ${compte(counts.warn, "avertissement")}.`
      }
      suite={
        error ? (
          <InlineError message={error} onDismiss={() => setError(null)} />
        ) : (
          exported && (
            <div className="out-attente">
              <Etat ton="fait">
                Enregistré, joins-le à ton ticket{"\u00a0"}: <code className="out-code">{exported}</code>
              </Etat>
              <div className="af-actions">
                <Bouton variante="lien" icone={FolderOpen} onClick={() => void reveal(exported)}>
                  Afficher le fichier
                </Bouton>
                <Copier texte={exported} label="Copier le chemin" variante="lien" onErreur={setError} />
              </div>
            </div>
          )
        )
      }
    >
      <Bouton variante="lien" onClick={openLogsPanel}>
        Ouvrir
      </Bouton>
      <Bouton icone={Download} occupe={exporting} disabled={pret && total === 0} onClick={() => void runExport()}>
        Exporter
      </Bouton>
    </Rang>
  );
}
