import { useCallback, useEffect, useState, type ReactNode } from "react";
import { FolderOpen, RefreshCw } from "lucide-react";
import { Avis, Bascule, Bouton, Choix, Curseur, Etat, Message, Rang } from "../../components/affiches";
import { InlineError } from "../../components/chat/ChatThread";
import { Portal } from "../../components/system/Portal";
import { formatIpcError } from "../../lib/errors";
import { getGameInfo, openInstallDir, type GameInfo } from "../../lib/launcher";
import { ORDI, selonOs } from "../../lib/plateforme";
import type { OnGameStart } from "../../lib/prefs";
import { getSystemSpecs, type SystemSpecs } from "../../lib/system";
import { Entretien } from "./GameMaintenance";
import { JournalDuJeu } from "./GameLogsCard";
import { usePreferences, type PreferencesEditor } from "./use-preferences";

// Onglet « Jeu » : réglages du lancement, fichiers du jeu, journal. Les
// fichiers et le journal ne dépendent pas des préférences : ils restent
// utilisables même si prefs.json est illisible (c'est justement là qu'on a
// besoin de « Réparer les fichiers du jeu »).

export function GameTab() {
  const editor = usePreferences();
  return (
    <>
      {editor.prefs ? (
        <Reglages prefs={editor.prefs} update={editor.update} />
      ) : editor.loadError ? (
        <Message
          erreur
          titre="Tes réglages n’ont pas pu être lus"
          actions={
            <Bouton icone={RefreshCw} occupe={editor.loading} onClick={editor.reload}>
              Réessayer
            </Bouton>
          }
        >
          {editor.loadError}
        </Message>
      ) : (
        <Etat ton="attente">Lecture de tes réglages…</Etat>
      )}

      <Groupe id="out-fichiers" titre="Fichiers du jeu">
        <Entretien />
        <Installation />
        <JournalDuJeu />
      </Groupe>

      <RetourEnregistrement editor={editor} />
    </>
  );
}

function Groupe({ id, titre, children }: { id: string; titre: string; children: ReactNode }) {
  return (
    <section className="out-groupe" aria-labelledby={id}>
      <header>
        <h2 id={id}>{titre}</h2>
      </header>
      {children}
    </section>
  );
}

// ── Réglages du lancement ──────────────────────────────────────────

const RAM_MIN_MB = 2048;
const RAM_STEP_MB = 512;
/** Plafond du curseur quand la RAM du PC est inconnue (ancien backend). */
const RAM_FALLBACK_MAX_MB = 16384;
/** Délai avant d'écrire prefs.json pendant qu'on fait glisser le curseur. */
const RAM_SAVE_DEBOUNCE_MS = 400;

const go = (mb: number) =>
  `${(mb / 1024).toLocaleString("fr-FR", { maximumFractionDigits: 1 })}\u00a0Go`;
const clamp = (v: number, min: number, max: number) => Math.min(max, Math.max(min, v));

const taille = (l: number, h: number) => ({ valeur: `${l}x${h}`, label: `${l} × ${h}` });
const TAILLES = [taille(1280, 720), taille(1920, 1080), taille(2560, 1440), taille(3840, 2160)];

const AU_LANCEMENT: { valeur: OnGameStart; label: string }[] = [
  { valeur: "minimize", label: "Se réduire" },
  { valeur: "stay", label: "Rester ouvert" },
];

const LANGUES = [
  { valeur: "fr", label: "Français" },
  { valeur: "en", label: "Anglais (bientôt)" },
];

// « Fermer = cacher » (src-tauri/src/tray.rs) : les gestes et l'endroit où
// retrouver le launcher ne sont pas les mêmes sous Windows et sur Mac.
const FERMETURE = selonOs(
  {
    garde: "La croix le range près de l’horloge ; clic droit sur son icône pour le quitter.",
    quitte: "La croix ferme complètement le launcher.",
  },
  {
    garde: "Le bouton rouge le garde dans le Dock et la barre des menus ; Cmd+Q le quitte.",
    quitte: "Le bouton rouge quitte complètement le launcher.",
  },
);

type PropsReglages = { prefs: NonNullable<PreferencesEditor["prefs"]>; update: PreferencesEditor["update"] };

function Reglages({ prefs, update }: PropsReglages) {
  const taillePrefs = taille(prefs.width, prefs.height);
  return (
    <>
      <Memoire prefs={prefs} update={update} />
      <Rang nom="Taille de la fenêtre" explication="À l’ouverture de Minecraft.">
        <Choix
          valeur={taillePrefs.valeur}
          options={TAILLES.some((t) => t.valeur === taillePrefs.valeur) ? TAILLES : [...TAILLES, taillePrefs]}
          onChange={(v) => {
            const [width, height] = v.split("x").map(Number);
            if (width > 0 && height > 0) update({ width, height });
          }}
        />
      </Rang>
      <Rang
        nom="Au lancement du jeu"
        explication={
          prefs.onGameStart === "stay"
            ? "Le launcher reste affiché, pratique pour suivre le journal."
            : "Le launcher se réduit et revient quand tu quittes le jeu."
        }
      >
        <Choix valeur={prefs.onGameStart} options={AU_LANCEMENT} onChange={(v) => update({ onGameStart: v })} />
      </Rang>
      <Rang nom="Garder en arrière-plan" explication={prefs.closeToTray ? FERMETURE.garde : FERMETURE.quitte}>
        <Bascule active={prefs.closeToTray} onChange={(v) => update({ closeToTray: v })} />
      </Rang>
      <Rang nom="Connexion automatique" explication="Rejoint Reborn sans passer par le menu du jeu.">
        <Bascule active={prefs.autoConnect} onChange={(v) => update({ autoConnect: v })} />
      </Rang>
      <Rang nom="Statut Discord" explication="Montre sur ton profil que tu joues à Reborn.">
        <Bascule active={prefs.discordRichPresence} onChange={(v) => update({ discordRichPresence: v })} />
      </Rang>
      <Rang nom="Langue" explication="Tout est en français pour l’instant.">
        <Choix valeur={prefs.language} options={LANGUES} onChange={(v) => update({ language: v })} />
      </Rang>
    </>
  );
}

function Memoire({ prefs, update }: PropsReglages) {
  const [specs, setSpecs] = useState<SystemSpecs | null>(null);
  useEffect(() => {
    let cancelled = false;
    getSystemSpecs()
      .then((s) => {
        if (!cancelled) setSpecs(s ?? null);
      })
      // Sans specs, le curseur garde ses bornes par défaut : rien de bloquant.
      .catch((err: unknown) => console.warn("[settings] détection de la RAM impossible :", err));
    return () => {
      cancelled = true;
    };
  }, []);

  // Bornes : plancher 2 Go, plafond = RAM du PC − 2 Go, − 4 Go sur Mac (règle
  // du backend, appliquée de toute façon à -Xmx au lancement), multiple du pas.
  // (Lecture prudente : un backend plus ancien n'envoie pas maxRamMb.)
  const rawMax: number | undefined = specs?.maxRamMb;
  const max = Math.max(
    RAM_MIN_MB,
    Math.floor((typeof rawMax === "number" && rawMax > 0 ? rawMax : RAM_FALLBACK_MAX_MB) / RAM_STEP_MB) * RAM_STEP_MB,
  );
  const recommended = clamp(specs?.recommendedRamMb ?? 4096, RAM_MIN_MB, max);
  const capped = specs !== null && typeof rawMax === "number" && prefs.ramMb > max;

  return (
    <Rang
      nom="Mémoire du jeu"
      explication={
        <>
          {recommended === 4096 ? `${go(4096)} suffisent pour Reborn.` : `${go(recommended)} conseillés sur ce ${ORDI}.`}
          {specs && specs.totalRamMb > 0 && (
            <small>
              Ton {ORDI} a {go(specs.totalRamMb)}, le jeu peut en prendre {go(max)} au plus.
            </small>
          )}
          {specs && prefs.ramMb !== recommended && (
            <button type="button" className="af-lien out-conseil" onClick={() => update({ ramMb: recommended })}>
              Mettre {go(recommended)}, la valeur conseillée
            </button>
          )}
        </>
      }
      suite={
        capped && (
          <Etat ton="erreur">
            Ton réglage de {go(prefs.ramMb)} dépasse ce que ce {ORDI} peut donner{"\u00a0"}: le jeu démarrera avec {go(max)}.
          </Etat>
        )
      }
    >
      <Curseur
        valeur={clamp(prefs.ramMb, RAM_MIN_MB, max)}
        min={RAM_MIN_MB}
        max={max}
        pas={RAM_STEP_MB}
        affiche={go}
        disabled={max <= RAM_MIN_MB}
        onChange={(v) => update({ ramMb: v }, { debounceMs: RAM_SAVE_DEBOUNCE_MS })}
      />
    </Rang>
  );
}

// ── Installation ───────────────────────────────────────────────────

function Installation() {
  const [info, setInfo] = useState<GameInfo | null>(null);
  const [infoError, setInfoError] = useState<string | null>(null);
  const [openError, setOpenError] = useState<string | null>(null);

  const loadInfo = useCallback(async () => {
    setInfoError(null);
    try {
      setInfo((await getGameInfo()) ?? null);
    } catch (err) {
      setInfoError(formatIpcError(err, "Impossible de lire l’installation"));
    }
  }, []);
  useEffect(() => {
    void loadInfo();
  }, [loadInfo]);

  async function openDir() {
    setOpenError(null);
    try {
      await openInstallDir();
    } catch (err) {
      setOpenError(formatIpcError(err, "Impossible d’ouvrir le dossier du jeu"));
    }
  }

  const attente = infoError ? "Indisponible" : "…";
  const entier = (n: number) => n.toLocaleString("fr-FR", { maximumFractionDigits: 0 });
  const pris =
    info && info.diskTotalGb > 0 ? clamp((info.diskTotalGb - info.diskFreeGb) / info.diskTotalGb, 0, 1) : 0;

  return (
    <>
      <Rang
        nom="Dossier du jeu"
        explication={info ? <code className="out-code">{info.installDir}</code> : attente}
        suite={
          (infoError && <InlineError message={infoError} onRetry={() => void loadInfo()} />) ||
          (openError && <InlineError message={openError} onDismiss={() => setOpenError(null)} />)
        }
      >
        <Bouton icone={FolderOpen} onClick={() => void openDir()}>
          Ouvrir
        </Bouton>
      </Rang>
      <Rang
        nom="Espace disque"
        explication={info ? `${entier(info.diskFreeGb)}\u00a0Go libres sur ${entier(info.diskTotalGb)}\u00a0Go.` : attente}
      >
        <div
          className="af-jauge out-disque"
          role="progressbar"
          aria-label="Espace disque utilisé"
          aria-valuemin={0}
          aria-valuemax={100}
          aria-valuenow={Math.round(pris * 100)}
        >
          <i style={{ transform: `scaleX(${pris})` }} />
        </div>
      </Rang>
      <Rang nom="Version du jeu" explication="Avec le modpack Reborn.">
        <small className="out-valeur">{info ? `Minecraft ${info.mcVersion}` : attente}</small>
      </Rang>
    </>
  );
}

// ── Retour d'enregistrement ────────────────────────────────────────

/** « Enregistré » en bas de l'écran ; en cas d'échec, la vraie cause reste
 *  affichée avec « Réessayer », où que soit la page. */
function RetourEnregistrement({ editor }: { editor: PreferencesEditor }) {
  const [dismissed, setDismissed] = useState<string | null>(null);
  // Nouvelle tentative = l'erreur repart à null : un nouvel échec, même
  // identique, se réaffiche.
  useEffect(() => {
    if (!editor.saveError) setDismissed(null);
  }, [editor.saveError]);

  if (editor.saveError && editor.saveError !== dismissed) {
    return (
      <Portal>
        <InlineError
          className="out-echec"
          message={editor.saveError}
          onRetry={editor.retrySave}
          onDismiss={() => setDismissed(editor.saveError)}
        />
      </Portal>
    );
  }
  return editor.saveState === "saved" ? <Avis>Enregistré</Avis> : null;
}
