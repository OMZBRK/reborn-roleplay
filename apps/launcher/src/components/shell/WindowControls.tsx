import { Minus, X } from "lucide-react";
import { getCurrentWindow } from "@tauri-apps/api/window";
import { estMac } from "../../lib/plateforme";
import { isTauri } from "../../lib/tauri";

// Réduire et fermer, en haut à droite. Pas d'« agrandir » : la fenêtre a une taille
// fixe (resizable:false, tauri.conf.json).
//
// 46 × 44 px par bouton : toute la hauteur de la barre. Le conteneur (.af-commandes,
// App.tsx) porte .no-drag et vient APRÈS la zone de déplacement dans la page : WebView2
// lit ces zones dans l'ordre, la dernière gagne.
//
// Fermer : win.close() passe par CloseRequested côté Rust (src-tauri/src/tray.rs),
// comme Alt+F4. Préférence closeToTray active (défaut) : la fenêtre est cachée dans la
// zone de notification ; sinon le launcher quitte.
//
// Sur Mac, rien : les boutons rouge, jaune et vert du système sont en haut à gauche
// (src-tauri/tauri.macos.conf.json), et la place leur est gardée dans coque.css
// (:root[data-os="mac"]).
export function WindowControls() {
  async function run(action: "minimize" | "close") {
    if (!isTauri) return;
    try {
      const win = getCurrentWindow();
      await (action === "minimize" ? win.minimize() : win.close());
    } catch (e) {
      console.warn(`[fenêtre] ${action === "minimize" ? "réduction" : "fermeture"} impossible :`, e);
    }
  }

  if (estMac) return null;

  return (
    <>
      <button type="button" className="af-commande" onClick={() => void run("minimize")} aria-label="Réduire" title="Réduire">
        <Minus aria-hidden />
      </button>
      <button
        type="button"
        className="af-commande af-commande--fermer"
        onClick={() => void run("close")}
        aria-label="Fermer le launcher"
        title="Fermer"
      >
        <X aria-hidden />
      </button>
    </>
  );
}
