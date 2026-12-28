import { AnimatePresence, motion } from "framer-motion";
import { X } from "lucide-react";
import { useRef, useState } from "react";
import { useLocation, useNavigate } from "react-router";
import { useTauriEvent } from "../hooks/use-tauri-event";
import { apostrophes } from "../lib/errors";
import type { GameDiagnostic, ModsPurgedEvent } from "../lib/launcher";
import { Bouton } from "./affiches";
import { openLogsPanel } from "./game-log/logs-panel-store";

// Toasts in-app du LogAnalyzer (game:diagnostic, emis pendant la partie) et
// des purges de mods (mods:purged, emis avant le lancement ou par la
// verification des fichiers). Monte une fois dans le layout authentifie.
//
// Un meme code n'apparait qu'une fois par partie (Fabric loggue chaque
// erreur 3-4 fois) ; a chaque nouvelle partie, les diagnostics de la
// precedente sont retires et peuvent reapparaitre.

type Item = {
  id: string;
  diag: GameDiagnostic;
  expanded: boolean;
};

const PURGED = "MODS_PURGED";
/** Codes reglés depuis la page Mods et Shaders (bouton « Retirer les mods incompatibles », cité par diagnostics.rs). */
const MODS_CODES = new Set<string>([PURGED, "MOD_MC_VERSION_MISMATCH", "FABRIC_MOD_RESOLUTION_FAILED"]);
/** Au-dela, les plus anciens sortent (la pile ne doit pas couvrir l'ecran). */
const MAX_ITEMS = 4;

// Titre lisible par code.
const TITLES: Record<string, string> = {
  MOD_MC_VERSION_MISMATCH: "Mod incompatible",
  FABRIC_MOD_RESOLUTION_FAILED: "Mods incompatibles",
  JVM_OUT_OF_MEMORY: "Mémoire insuffisante",
  JVM_MAIN_CLASS_NOT_FOUND: "Installation incomplète",
  SERVER_UNREACHABLE: "Serveur injoignable",
  MC_AUTH_INVALID: "Session Minecraft refusée",
  MC_INVALID_UUID: "Identifiant de joueur invalide",
  GPU_DRIVER_ISSUE: "Carte graphique",
  MC_CRASH_REPORT: "Minecraft a planté",
  AUDIO_UNAVAILABLE: "Son indisponible",
  [PURGED]: "Mods retirés",
};

let nextId = 1;

function purgedDiagnostic(e: ModsPurgedEvent): GameDiagnostic | null {
  const removed = Array.isArray(e?.removed) ? e.removed : [];
  if (removed.length === 0) return null;
  const n = removed.length;
  const s = n > 1 ? "s" : "";
  const version = e.targetMcVersion ? ` avec Minecraft ${e.targetMcVersion}` : "";
  return {
    code: PURGED,
    severity: "warning",
    message: `${n} mod${s} retiré${s} du dossier mods : absent${s} de la liste du serveur ou incompatible${s}${version}.`,
    hint: "Seuls les mods fournis par Reborn sont acceptés. Les mods optionnels s’activent dans Mods et Shaders.",
    // Le backend envoie des noms de fichiers ; on tolere d'anciens chemins.
    details: removed.map((p) => `· ${p.split(/[\\/]/).pop() ?? p}`).join("\n"),
  };
}

export function DiagnosticToast() {
  const navigate = useNavigate();
  const { pathname } = useLocation();
  const [items, setItems] = useState<Item[]>([]);
  const seen = useRef<Set<string>>(new Set());

  function push(diag: GameDiagnostic) {
    setItems((prev) => {
      const next = [...prev, { id: `d-${nextId++}`, diag, expanded: false }];
      return next.length > MAX_ITEMS ? next.slice(next.length - MAX_ITEMS) : next;
    });
  }

  // Nouvelle partie : on oublie les diagnostics de la precedente. Les purges
  // restent (celle de ce lancement arrive juste avant game:started).
  useTauriEvent("game:started", () => {
    seen.current.clear();
    setItems((prev) => prev.filter((i) => i.diag.code === PURGED));
  });

  // Crash : le modal de rapport prend le relais du toast « Minecraft a
  // planté », qui répéterait son résumé et resterait par-dessus l'accueil
  // une fois le modal fermé.
  useTauriEvent("game:crashed", () => {
    setItems((prev) => prev.filter((i) => i.diag.code !== "MC_CRASH_REPORT"));
  });

  useTauriEvent("game:diagnostic", (d) => {
    if (!d?.code || seen.current.has(d.code)) return;
    seen.current.add(d.code);
    push(d);
  });

  useTauriEvent("mods:purged", (e) => {
    const diag = purgedDiagnostic(e);
    if (diag) push(diag);
  });

  function dismiss(id: string) {
    setItems((prev) => {
      const target = prev.find((i) => i.id === id);
      // Un diagnostic ferme peut reapparaitre si le probleme se reproduit.
      if (target) seen.current.delete(target.diag.code);
      return prev.filter((i) => i.id !== id);
    });
  }

  function dismissAll() {
    seen.current.clear();
    setItems([]);
  }

  function toggleExpand(id: string) {
    setItems((prev) => prev.map((i) => (i.id === id ? { ...i, expanded: !i.expanded } : i)));
  }

  return (
    <div className="af-avis-jeu" role="region" aria-label="Notifications du jeu">
      <AnimatePresence initial={false}>
        {items.length > 1 && (
          <motion.div key="tout-fermer" layout="position" exit={{ opacity: 0 }}>
            <Bouton className="bg-surface-elevated" onClick={dismissAll}>
              Tout fermer ({items.length})
            </Bouton>
          </motion.div>
        )}
        {items.map((item) => {
          const { diag } = item;
          const isPurge = diag.code === PURGED;
          return (
            <motion.div
              key={item.id}
              layout="position"
              initial={{ opacity: 0, x: 24 }}
              animate={{ opacity: 1, x: 0 }}
              exit={{ opacity: 0, x: 24 }}
              transition={{ duration: 0.2, ease: [0.16, 0.8, 0.24, 1] }}
              role={diag.severity === "warning" ? "status" : "alert"}
              data-gravite={diag.severity}
              className="af-avis-carte"
            >
              {/* Le code reste dans l'infobulle : l'équipe en a besoin, pas le joueur. */}
              <p className="af-avis-titre" title={diag.code}>
                {TITLES[diag.code] ?? "Diagnostic du jeu"}
              </p>
              <p>{apostrophes(diag.message)}</p>
              {diag.hint && <p className="af-petit mt-1">{apostrophes(diag.hint)}</p>}

              <div className="af-actions">
                {MODS_CODES.has(diag.code) && (
                  <Bouton
                    variante="lien"
                    onClick={() => {
                      navigate("/mods");
                      dismiss(item.id);
                    }}
                  >
                    Voir les mods
                  </Bouton>
                )}
                {!isPurge && pathname !== "/journal" && (
                  <Bouton variante="lien" onClick={openLogsPanel}>
                    Ouvrir le journal
                  </Bouton>
                )}
                {diag.details && (
                  <Bouton variante="lien" aria-expanded={item.expanded} onClick={() => toggleExpand(item.id)}>
                    {isPurge
                      ? item.expanded
                        ? "Masquer les fichiers"
                        : "Voir les fichiers"
                      : item.expanded
                        ? "Masquer l’extrait"
                        : "Voir l’extrait"}
                  </Bouton>
                )}
              </div>
              {item.expanded && diag.details && <pre className="af-extrait af-defile">{diag.details}</pre>}

              <button type="button" onClick={() => dismiss(item.id)} className="af-fermer" aria-label="Fermer la notification">
                <X aria-hidden />
              </button>
            </motion.div>
          );
        })}
      </AnimatePresence>
    </div>
  );
}
