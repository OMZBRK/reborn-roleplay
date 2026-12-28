import { JournalPage } from "../components/game-log/LogsPanel";

/**
 * Journal du jeu, en pleine page (« Plus », Ton jeu). Le même journal s'ouvre aussi en
 * fenêtre par-dessus tout depuis un avis ou un plantage : openLogsPanel().
 */
export function Journal() {
  return <JournalPage />;
}
