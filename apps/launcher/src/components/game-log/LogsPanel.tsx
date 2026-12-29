import { useEffect, useLayoutEffect, useMemo, useRef, useState, type ReactNode } from "react";
import { Check, Copy, Download, FolderOpen, X } from "lucide-react";
import { revealItemInDir } from "@tauri-apps/plugin-opener";
import { cn } from "../../lib/cn";
import { formatIpcError } from "../../lib/errors";
import { openInstallDir } from "../../lib/launcher";
import { exportLogs, formatLogLines, formatLogTime, LOG_BUFFER_MAX, type LogLevel } from "../../lib/logs";
import { compte } from "../../lib/moment";
import { useGameRunning, useGameWindowReady } from "../../stores/game-store";
import {
  useFilteredLogs,
  useLogCounts,
  useLogsStore,
  type LogEntry,
  type LogStreamFilter,
} from "../../stores/logs-store";
import { Bouton, Choix, Etat, garderTab, Message, PiedDecor, Recherche, TitrePage } from "../affiches";
import { InlineError } from "../chat/ChatThread";
import { BandeDeplacement } from "../system/BandeDeplacement";
import { Portal } from "../system/Portal";
import { closeLogsPanel, useLogsPanelStore } from "./logs-panel-store";

// « Journal du jeu » : stdout + stderr de Minecraft (tampon de LOG_BUFFER_MAX
// lignes tenu par stores/logs-store.ts, recale sur le tampon Rust). Le meme
// journal sert deux fois :
//   - <JournalPage> : la page /journal, ouverte depuis le compte ;
//   - <LogsPanel> : une fenetre par-dessus tout, ouverte via openLogsPanel()
//     depuis l'avis de diagnostic, l'ecran de crash ou l'accueil, pour lire le
//     journal sans quitter ce qu'on faisait.
// La fenetre est montee une fois (CrashStub) : l'hote ne lit que
// `open`, la boite de dialogue (abonnee aux lignes) n'existe qu'ouverte —
// rien ne se re-rend toutes les 250 ms quand le panneau est ferme.
//
// Liste virtualisee sans dependance : lignes a hauteur fixe (ROW_H, pas de
// retour a la ligne, defilement horizontal), seules les lignes visibles
// (+ OVERSCAN) sont rendues. Suivi automatique de la fin, coupe des que le
// joueur remonte, repris quand il revient en bas ; hors suivi, la ligne en
// haut de l'ecran reste en place quand le tampon decale (anciennes lignes
// ecartees) ou quand un filtre change.

/** Hauteur d'une ligne, la même que --ligne dans outils.css. */
const ROW_H = 30;
const OVERSCAN = 12;
/** Au-dela, la ligne est coupee a l'affichage (la copie garde tout). */
const RENDER_MAX = 2000;
/** Largeur fixe de la colonne de l'heure (8ch) et des marges. */
const PREFIX_CH = 14;

const LEVELS: { level: LogLevel; label: string }[] = [
  { level: "error", label: "Erreurs" },
  { level: "warn", label: "Avertissements" },
  { level: "info", label: "Infos" },
  { level: "debug", label: "Détails" },
];

const FLUX: { valeur: LogStreamFilter; label: string }[] = [
  { valeur: "all", label: "Toutes les sorties" },
  { valeur: "out", label: "Sortie normale" },
  { valeur: "err", label: "Sortie d’erreur" },
];

const nf = new Intl.NumberFormat("fr-FR");

/** Hote de la fenetre : a monter une seule fois. */
export function LogsPanel() {
  const open = useLogsPanelStore((s) => s.open);

  // Échap ne ferme que cette fenêtre. L'écouteur est posé au montage du
  // launcher, donc avant celui de la fenêtre de plantage (Modale, sur window
  // aussi) : il passe le premier et arrête la touche. Dans une recherche
  // remplie, Échap la vide d'abord.
  useEffect(() => {
    const echap = (e: KeyboardEvent) => {
      if (e.key !== "Escape" || !useLogsPanelStore.getState().open) return;
      e.preventDefault();
      e.stopImmediatePropagation();
      const { query, setQuery } = useLogsStore.getState();
      if (query && document.activeElement?.matches(".out-journal--fenetre input")) setQuery("");
      else closeLogsPanel();
    };
    window.addEventListener("keydown", echap, true);
    return () => window.removeEventListener("keydown", echap, true);
  }, []);

  return <Portal>{open && <Journal />}</Portal>;
}

/** Le journal en pleine page (/journal). */
export function JournalPage() {
  return <Journal enPage />;
}

type Notice = { tone: "error"; text: string } | { tone: "exported"; path: string };

function Journal({ enPage = false }: { enPage?: boolean }) {
  const openNonce = useLogsPanelStore((s) => s.openNonce);
  const filtered = useFilteredLogs();
  const counts = useLogCounts();
  const total = useLogsStore((s) => s.lines.length);
  const pret = useLogsStore((s) => s.pret);
  const dropped = useLogsStore((s) => s.dropped);
  const levels = useLogsStore((s) => s.levels);
  const stream = useLogsStore((s) => s.stream);
  const query = useLogsStore((s) => s.query);
  const toggleLevel = useLogsStore((s) => s.toggleLevel);
  const setStream = useLogsStore((s) => s.setStream);
  const setQuery = useLogsStore((s) => s.setQuery);
  const resetFilters = useLogsStore((s) => s.resetFilters);
  const running = useGameRunning();
  const windowReady = useGameWindowReady();

  const scrollRef = useRef<HTMLDivElement>(null);
  const searchRef = useRef<HTMLInputElement>(null);

  const [follow, setFollow] = useState(true);
  const [scrollTop, setScrollTop] = useState(0);
  const [viewH, setViewH] = useState(400);
  const [copied, setCopied] = useState(false);
  const [exporting, setExporting] = useState(false);
  const [notice, setNotice] = useState<Notice | null>(null);

  // Ligne en haut de l'ecran (id + decalage) : sert a la garder en place
  // quand la liste change hors suivi.
  const anchorRef = useRef<{ id: number; offset: number } | null>(null);
  const filteredRef = useRef(filtered);
  filteredRef.current = filtered;
  const rafRef = useRef(0);

  const q = query.trim().toLowerCase();
  const filtersActive =
    !!q || stream !== "all" || LEVELS.some(({ level }) => levels[level] === false);

  // Ouverture (ou re-ouverture) : on suit la fin et on se recale sur le
  // tampon Rust (lignes recues avant le montage du launcher, rechargement).
  // Le saut explicite couvre une re-ouverture (follow peut deja valoir true).
  useEffect(() => {
    setFollow(true);
    const el = scrollRef.current;
    if (el) el.scrollTop = el.scrollHeight;
    void useLogsStore.getState().hydrate();
  }, [openNonce]);

  // Focus (fenetre) : recherche a l'ouverture, element d'origine a la fermeture.
  useEffect(() => {
    if (enPage) return;
    const previous = document.activeElement as HTMLElement | null;
    searchRef.current?.focus({ preventScroll: true });
    return () => {
      if (previous && document.contains(previous)) previous.focus({ preventScroll: true });
    };
  }, [enPage]);

  // Ctrl+F (Cmd+F) : la recherche. La page se tait quand la fenêtre est
  // ouverte au-dessus d'elle.
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (enPage && useLogsPanelStore.getState().open) return;
      if (!(e.ctrlKey || e.metaKey) || e.key.toLowerCase() !== "f") return;
      e.preventDefault();
      searchRef.current?.focus();
      searchRef.current?.select();
    };
    window.addEventListener("keydown", onKey, true);
    return () => window.removeEventListener("keydown", onKey, true);
  }, [enPage]);

  // Hauteur visible de la liste.
  useEffect(() => {
    const el = scrollRef.current;
    if (!el) return;
    setViewH(el.clientHeight);
    const ro = new ResizeObserver(() => setViewH(el.clientHeight));
    ro.observe(el);
    return () => {
      ro.disconnect();
      if (rafRef.current) cancelAnimationFrame(rafRef.current);
    };
  }, []);

  // Positionnement apres chaque changement de liste ou de hauteur (bandeau
  // hors ligne, message d'export) : fin du journal en
  // suivi, sinon ligne d'ancrage conservee. setScrollTop synchrone (avant
  // peinture) pour ne jamais afficher une fenetre de lignes perimee.
  useLayoutEffect(() => {
    const el = scrollRef.current;
    if (!el) return;
    if (follow) {
      el.scrollTop = el.scrollHeight;
    } else {
      const anchor = anchorRef.current;
      if (anchor) {
        const target = lowerBoundById(filtered, anchor.id) * ROW_H + anchor.offset;
        if (Math.abs(el.scrollTop - target) >= 1) el.scrollTop = target;
      }
    }
    setScrollTop(el.scrollTop);
    updateAnchor(el.scrollTop); // ne lit que des refs
  }, [filtered, follow, viewH]);

  function updateAnchor(top: number) {
    const list = filteredRef.current;
    const idx = Math.floor(top / ROW_H);
    const line = list[Math.min(idx, list.length - 1)];
    anchorRef.current = line ? { id: line.id, offset: top - idx * ROW_H } : null;
  }

  function onScroll() {
    const el = scrollRef.current;
    if (!el) return;
    updateAnchor(el.scrollTop);
    // Suivi coupe des que le joueur remonte, repris quand il revient en bas.
    const atBottom = el.scrollHeight - el.scrollTop - el.clientHeight <= ROW_H * 1.5;
    setFollow(atBottom);
    if (!rafRef.current) {
      rafRef.current = requestAnimationFrame(() => {
        rafRef.current = 0;
        if (scrollRef.current) setScrollTop(scrollRef.current.scrollTop);
      });
    }
  }

  // Fenetre de lignes rendues.
  const start = Math.max(0, Math.floor(scrollTop / ROW_H) - OVERSCAN);
  const end = Math.min(filtered.length, Math.ceil((scrollTop + viewH) / ROW_H) + OVERSCAN);
  const windowLines = filtered.slice(start, end);

  // Largeur du contenu (en ch, police mono) : stable pendant le defilement
  // vertical, sinon la barre horizontale sauterait d'une fenetre a l'autre.
  const widthCh = useMemo(() => {
    let max = 0;
    for (const l of filtered) {
      const len = Math.min(l.text.length, RENDER_MAX) + tabCount(l.text) * 3;
      if (len > max) max = len;
    }
    return max + PREFIX_CH;
  }, [filtered]);

  async function copyVisible() {
    if (!filtered.length) return;
    try {
      await navigator.clipboard.writeText(formatLogLines(filtered));
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1800);
    } catch (err) {
      setNotice({ tone: "error", text: formatIpcError(err, "Copie impossible") });
    }
  }

  async function exportAll() {
    setExporting(true);
    setNotice(null);
    try {
      const path = await exportLogs();
      if (!path) throw new Error("aucun fichier n’a été écrit");
      setNotice({ tone: "exported", path });
    } catch (err) {
      setNotice({ tone: "error", text: formatIpcError(err, "Export du journal impossible") });
    } finally {
      setExporting(false);
    }
  }

  /** Le fichier exporté dans l'explorateur, ou le dossier du jeu (il contient logs/). */
  async function ouvrirDossier(fichier?: string) {
    try {
      await (fichier ? revealItemInDir(fichier) : openInstallDir());
    } catch (err) {
      setNotice({ tone: "error", text: formatIpcError(err, "Impossible d’ouvrir le dossier") });
    }
  }

  function jumpToEnd() {
    setFollow(true);
    const el = scrollRef.current;
    if (el) el.scrollTop = el.scrollHeight;
  }

  const etat = running
    ? windowReady
      ? "Partie en cours"
      : "Minecraft démarre"
    : total > 0
      ? "Dernière partie"
      : null;

  const recherche = (
    <Recherche
      valeur={query}
      onChange={setQuery}
      etiquette="Chercher dans le journal"
      raccourci
      ref={searchRef}
    />
  );

  const contenu = (
    <>
      {total > 0 && (
        <div className="out-journal-filtres">
          <div role="group" aria-label="Lignes affichées">
            {LEVELS.filter((l) => l.level !== "debug" || counts.debug > 0).map((l) => (
              <button
                key={l.level}
                type="button"
                className="out-case"
                aria-pressed={levels[l.level] !== false}
                onClick={() => toggleLevel(l.level)}
              >
                <Check aria-hidden />
                {l.label} <small>{nf.format(counts[l.level] ?? 0)}</small>
              </button>
            ))}
          </div>
          <Choix etiquette="Sortie affichée" valeur={stream} options={FLUX} onChange={setStream} />
          <button
            type="button"
            className="out-case"
            aria-pressed={follow}
            title={follow ? "Décoche pour figer le journal" : "Va à la dernière ligne et y reste"}
            onClick={() => (follow ? setFollow(false) : jumpToEnd())}
          >
            <Check aria-hidden />
            Suivre la fin
          </button>
        </div>
      )}

      {notice?.tone === "error" && (
        <InlineError className="out-journal-mot" message={notice.text} onDismiss={() => setNotice(null)} />
      )}
      {notice?.tone === "exported" && (
        <div className="out-journal-mot">
          <Etat ton="fait">
            Enregistré dans <code className="out-code">{notice.path}</code>{" "}
            <Bouton variante="lien" onClick={() => void ouvrirDossier(notice.path)}>
              Afficher le fichier
            </Bouton>
          </Etat>
          <button type="button" className="out-croix" aria-label="Masquer ce message" onClick={() => setNotice(null)}>
            <X aria-hidden />
          </button>
        </div>
      )}

      <div className="out-journal-lignes">
        <div
          ref={scrollRef}
          onScroll={onScroll}
          tabIndex={filtered.length ? 0 : -1}
          role="log"
          aria-live="off"
          aria-label="Lignes du journal"
          className="af-defile"
        >
          {/* Sans transition : animations de Windows coupées, globals.css en met une de 1 ms partout. La hauteur arriverait
              une image après le saut à la fin, qui s’arrêterait en haut du journal. */}
          <div style={{ height: filtered.length * ROW_H, minWidth: `${widthCh}ch`, transitionProperty: "none" }}>
            <div style={{ transform: `translateY(${start * ROW_H}px)`, transitionProperty: "none" }}>
              {windowLines.map((l) => (
                <LogRow key={l.id} line={l} query={q} />
              ))}
            </div>
          </div>
        </div>
        {filtered.length === 0 &&
          (total === 0 ? (
            // Pas avant d'avoir lu le tampon du Rust, une ou deux images après l'ouverture.
            pret && (
              <Message titre="Le journal est vide">
                Il se remplit dès que tu lances le jeu, et garde ta dernière partie.
              </Message>
            )
          ) : (
            <Message pose={null} titre="Aucune ligne trouvée" actions={<Bouton onClick={resetFilters}>Tout afficher</Bouton>}>
              Tes filtres cachent toutes les lignes.
            </Message>
          ))}
      </div>

      <div className="af-actions out-journal-actions">
        <Bouton
          icone={copied ? Check : Copy}
          disabled={!filtered.length}
          title={filtersActive ? "Copie seulement les lignes affichées" : undefined}
          onClick={() => void copyVisible()}
        >
          {copied ? "Copié" : "Copier"}
        </Bouton>
        <Bouton
          icone={Download}
          occupe={exporting}
          title="Écrit tout le journal dans un fichier à joindre à un ticket"
          onClick={() => void exportAll()}
        >
          Exporter
        </Bouton>
        <Bouton icone={FolderOpen} onClick={() => void ouvrirDossier()}>
          Ouvrir le dossier
        </Bouton>
        {etat && (
          <span className="af-petit">
            {etat}
            {total > 0 &&
              `, ${filtersActive ? `${nf.format(filtered.length)} sur ${compte(total, "ligne")}` : compte(total, "ligne")}`}
          </span>
        )}
      </div>

      {dropped > 0 && (
        <p className="af-petit out-journal-coupe">
          Le journal garde les {nf.format(LOG_BUFFER_MAX)} dernières lignes, {compte(dropped, "plus ancienne")}{" "}
          {dropped > 1 ? "ont" : "a"} été retirée{dropped > 1 && "s"}.
        </p>
      )}
    </>
  );

  if (enPage) {
    return (
      <div className="af-travail out-journal out-journal--page">
        <PiedDecor decor="porte" />
        <TitrePage droite={recherche}>Journal du jeu</TitrePage>
        {contenu}
      </div>
    );
  }
  return (
    <div
      className="af-fond out-journal-fond"
      onMouseDown={(e) => {
        if (e.target === e.currentTarget) closeLogsPanel();
      }}
    >
      <BandeDeplacement />
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="out-journal-titre"
        onKeyDown={garderTab}
        className="out-journal out-journal--fenetre"
      >
        <header>
          <h2 id="out-journal-titre">Journal du jeu</h2>
          {recherche}
        </header>
        {contenu}
        <button type="button" onClick={closeLogsPanel} aria-label="Fermer le journal" className="af-fermer">
          <X aria-hidden />
        </button>
      </div>
    </div>
  );
}

/** L'heure que Minecraft ecrit deja en tete de ligne : la colonne de gauche la donne. */
const HEURE = /^\[\d\d:\d\d:\d\d\] /;

function LogRow({ line, query }: { line: LogEntry; query: string }) {
  const raw = line.text.replace(HEURE, "").replace(/\t/g, "    ");
  const text =
    raw.length > RENDER_MAX
      ? `${raw.slice(0, RENDER_MAX)} … (${nf.format(raw.length - RENDER_MAX)} caractères de plus dans la copie)`
      : raw;
  const grave = line.level === "error" || line.level === "warn";
  return (
    <div className={cn("out-ligne", `out-ligne--${line.level}`)}>
      <span>{formatLogTime(line.t)}</span>
      {grave && <span className="reborn-sr-only">{line.level === "error" ? "Erreur" : "Avertissement"}</span>}
      <span>{highlight(text, query)}</span>
    </div>
  );
}

/** Surligne les occurrences de `q` (deja en minuscules) dans `text`. */
function highlight(text: string, q: string): ReactNode {
  if (!q) return text;
  const lower = text.toLowerCase();
  // Casse a longueur variable (rare) : pas de surlignage plutot qu'un decalage.
  if (lower.length !== text.length) return text;
  const parts: ReactNode[] = [];
  let i = 0;
  let k = 0;
  for (let j = lower.indexOf(q); j >= 0; j = lower.indexOf(q, i)) {
    if (j > i) parts.push(text.slice(i, j));
    parts.push(
      <mark key={k++} className="af-marque-mot">
        {text.slice(j, j + q.length)}
      </mark>,
    );
    i = j + q.length;
  }
  if (!parts.length) return text;
  if (i < text.length) parts.push(text.slice(i));
  return parts;
}

function tabCount(s: string): number {
  let n = 0;
  for (let i = s.indexOf("\t"); i >= 0; i = s.indexOf("\t", i + 1)) n++;
  return n;
}

/** Premier index dont l'id est >= `id` (les ids sont croissants). */
function lowerBoundById(list: readonly LogEntry[], id: number): number {
  let lo = 0;
  let hi = list.length;
  while (lo < hi) {
    const mid = (lo + hi) >>> 1;
    if (list[mid].id < id) lo = mid + 1;
    else hi = mid;
  }
  return lo;
}
