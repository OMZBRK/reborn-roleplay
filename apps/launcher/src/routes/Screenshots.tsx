import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { FolderOpen, Loader2, RefreshCw } from "lucide-react";
import type { ScreenshotRecord } from "../lib/screenshots-types";
import {
  deleteScreenshot,
  listScreenshots,
  openScreenshotsFolder,
  shareScreenshot,
  shotBackground,
  toRecord,
  toggleScreenshotFavorite,
} from "../lib/screenshots";
import { formatIpcError } from "../lib/errors";
import { ORDI } from "../lib/plateforme";
import {
  ScreenshotsToolbar,
  type ScreenshotView,
} from "../components/screenshots/ScreenshotsToolbar";
import {
  ScreenshotsFilters,
  type ScreenshotSort,
} from "../components/screenshots/ScreenshotsFilters";
import { ScreenshotThumb } from "../components/screenshots/ScreenshotThumb";
import { ScreenshotsEmpty } from "../components/screenshots/ScreenshotsEmpty";
import { ScreenshotLightbox } from "../components/screenshots/ScreenshotLightbox";
import { ShareCaptionModal } from "../components/screenshots/ShareCaptionModal";
import { Confirmation } from "../components/system/Confirmation";

// Page Screenshots — branchée sur le vrai dossier de captures via les
// commandes Tauri `screenshots_*` (cf lib/screenshots.ts). Les captures et
// les favoris sont partagés avec la galerie in-game du mod-hud (même dossier
// de jeu). Le filtre / tri / recherche restent côté frontend.
// Chaque échec affiche la cause réelle renvoyée par le Rust (chemin, erreur
// Windows, réponse de l'API…) : écran d'erreur + Réessayer si la lecture du
// dossier échoue, message éphémère pour les actions.

const FLASH_MS = 2600;
const FLASH_ERROR_MS = 8000;

const plural = (n: number, one: string, many: string) => `${n} ${n > 1 ? many : one}`;

function sizeBytesOf(s: ScreenshotRecord): number {
  return s.sizeBytes ?? 0;
}

function sortKey(s: ScreenshotRecord): number {
  return s.modifiedMs ?? 0;
}

export function Screenshots() {
  const [records, setRecords] = useState<ScreenshotRecord[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [busy, setBusy] = useState<string | null>(null);
  const [flash, setFlash] = useState<{ text: string; error: boolean } | null>(null);
  const flashTimer = useRef<number | null>(null);

  const [query, setQuery] = useState("");
  const [view, setView] = useState<ScreenshotView>("grid");
  const [sort, setSort] = useState<ScreenshotSort>("newest");
  const [onlyFavorites, setOnlyFavorites] = useState(false);
  const [openShot, setOpenShot] = useState<ScreenshotRecord | null>(null);
  const [sharingShot, setSharingShot] = useState<ScreenshotRecord | null>(null);
  const [deletingShot, setDeletingShot] = useState<ScreenshotRecord | null>(null);

  const toast = useCallback((text: string, error = false) => {
    setFlash({ text, error });
    if (flashTimer.current !== null) window.clearTimeout(flashTimer.current);
    flashTimer.current = window.setTimeout(() => setFlash(null), error ? FLASH_ERROR_MS : FLASH_MS);
  }, []);
  useEffect(
    () => () => {
      if (flashTimer.current !== null) window.clearTimeout(flashTimer.current);
    },
    [],
  );

  // Captures affichées au moment d'une actualisation ratée (cf reload).
  const nbCaptures = useRef(0);
  useEffect(() => {
    nbCaptures.current = records.length;
  }, [records]);

  const reload = useCallback(async () => {
    setLoading(true);
    try {
      const items = await listScreenshots();
      setRecords(items.map(toRecord));
      setLoadError(null);
    } catch (e) {
      const msg = formatIpcError(e);
      setLoadError(msg);
      // Des captures déjà affichées restent visibles : simple message. Sans
      // elles, l'erreur est au centre de la page, une seule fois.
      if (nbCaptures.current > 0) toast(msg, true);
    } finally {
      setLoading(false);
    }
  }, [toast]);

  useEffect(() => {
    void reload();
  }, [reload]);

  const filtered = useMemo<ScreenshotRecord[]>(() => {
    let next = records.slice();

    if (onlyFavorites) next = next.filter((s) => s.pinned);
    if (query) {
      const q = query.toLowerCase();
      next = next.filter((s) => s.title.toLowerCase().includes(q));
    }

    switch (sort) {
      case "newest":
        next.sort((a, b) => sortKey(b) - sortKey(a));
        break;
      case "oldest":
        next.sort((a, b) => sortKey(a) - sortKey(b));
        break;
      case "size":
        next.sort((a, b) => sizeBytesOf(b) - sizeBytesOf(a));
        break;
    }
    return next;
  }, [records, query, sort, onlyFavorites]);

  const totalSizeMb = useMemo(() => {
    const sum = filtered.reduce((acc, s) => acc + sizeBytesOf(s), 0);
    return (sum / 1_000_000).toFixed(1);
  }, [filtered]);

  const pinnedCount = useMemo(
    () => records.filter((s) => s.pinned).length,
    [records],
  );

  function reset() {
    setQuery("");
    setSort("newest");
    setOnlyFavorites(false);
  }

  function openAt(shot: ScreenshotRecord) {
    setOpenShot(shot);
  }
  function navOffset(delta: number) {
    if (!openShot) return;
    const idx = filtered.findIndex((s) => s.id === openShot.id);
    if (idx === -1) return;
    const nextIdx = (idx + delta + filtered.length) % filtered.length;
    const next = filtered[nextIdx];
    if (next) setOpenShot(next);
  }

  // ── Actions ────────────────────────────────────────────────────────

  async function handleToggleFavorite(shot: ScreenshotRecord) {
    if (!shot.fileName) return;
    // Optimiste : bascule localement puis persiste sur disque.
    setRecords((rs) =>
      rs.map((r) => (r.id === shot.id ? { ...r, pinned: !r.pinned } : r)),
    );
    setOpenShot((cur) =>
      cur && cur.id === shot.id ? { ...cur, pinned: !cur.pinned } : cur,
    );
    try {
      await toggleScreenshotFavorite(shot.fileName);
    } catch (e) {
      toast(formatIpcError(e, "Favori non enregistré"), true);
      void reload(); // rollback via la source de vérité disque
    }
  }

  function handleDelete(shot: ScreenshotRecord) {
    if (!shot.fileName) return;
    setDeletingShot(shot); // ouvre la confirmation
  }

  async function confirmDelete() {
    const shot = deletingShot;
    if (!shot?.fileName) return;
    setDeletingShot(null);
    setBusy(shot.id);
    try {
      await deleteScreenshot(shot.fileName);
      setRecords((rs) => rs.filter((r) => r.id !== shot.id));
      setOpenShot((cur) => (cur && cur.id === shot.id ? null : cur));
      toast("Capture supprimée");
    } catch (e) {
      toast(formatIpcError(e, `Impossible de supprimer « ${shot.title} »`), true);
    } finally {
      setBusy(null);
    }
  }

  function handleShare(shot: ScreenshotRecord) {
    if (!shot.fileName) return;
    setSharingShot(shot); // ouvre la modale centrée (remplace window.prompt)
  }

  async function confirmShare(caption: string) {
    const shot = sharingShot;
    if (!shot?.fileName) return;
    setBusy(shot.id);
    try {
      await shareScreenshot(shot.fileName, caption || undefined);
      toast("Capture partagée sur le feed");
      setSharingShot(null);
    } catch (e) {
      toast(formatIpcError(e, "Partage impossible"), true);
    } finally {
      setBusy(null);
    }
  }

  async function handleOpenFolder() {
    try {
      await openScreenshotsFolder();
    } catch (e) {
      toast(formatIpcError(e, "Impossible d'ouvrir le dossier des captures"), true);
    }
  }

  const isFresh = !loading && !loadError && records.length === 0;
  const isFiltered = filtered.length === 0 && !isFresh && !loading;

  return (
    <div className="reborn-shots-page reborn-radial-bg-strong reborn-pattern-overlay">
      <div className="reborn-shots-scroll" aria-busy={busy ? true : undefined}>
        <header className="reborn-shots-head">
          <div>
            <h1 className="font-display text-4xl tracking-wide">Screenshots</h1>
            <div className="reborn-shots-subhead">
              <span>Tes captures in-game</span>
              <span className="reborn-shots-subhead-dot" aria-hidden />
              <span>Synchronisées avec la galerie du jeu</span>
            </div>
          </div>
          <div className="flex min-w-0 items-center gap-2">
            {/* Toujours présent (vide au repos) : la région « status » doit
                exister avant le message pour que les lecteurs d'écran le lisent. */}
            <span
              className="reborn-shots-flash"
              data-error={flash?.error || undefined}
              data-empty={flash ? undefined : true}
              role="status"
              aria-live="polite"
            >
              {flash?.text}
            </span>
            <button
              type="button"
              className="reborn-shots-head-btn"
              onClick={handleOpenFolder}
            >
              <FolderOpen className="h-3 w-3" aria-hidden />
              Ouvrir le dossier
            </button>
            <button
              type="button"
              className="reborn-shots-head-btn reborn-shots-head-btn--primary"
              onClick={() => void reload()}
              disabled={loading}
            >
              {loading ? (
                <Loader2 className="h-3 w-3 animate-spin" aria-hidden />
              ) : (
                <RefreshCw className="h-3 w-3" aria-hidden />
              )}
              Actualiser
            </button>
          </div>
        </header>

        {loading && records.length === 0 ? (
          <div className="reborn-shots-loading" role="status">
            <Loader2 className="h-5 w-5 animate-spin" aria-hidden />
            <span>Lecture des captures…</span>
          </div>
        ) : loadError && records.length === 0 ? (
          <ScreenshotsEmpty
            variant="error"
            message={loadError}
            onRetry={() => void reload()}
            onOpenFolder={handleOpenFolder}
          />
        ) : isFresh ? (
          <ScreenshotsEmpty variant="fresh" onOpenFolder={handleOpenFolder} />
        ) : (
          <div className="reborn-shots-layout">
            <div className="min-w-0">
              <ScreenshotsToolbar
                query={query}
                setQuery={setQuery}
                view={view}
                setView={setView}
              />

              {isFiltered ? (
                <ScreenshotsEmpty variant="no-match" onReset={reset} />
              ) : (
                <>
                  {view === "grid" && (
                    <div className="reborn-shots-grid">
                      {filtered.map((s) => (
                        <ScreenshotThumb
                          key={s.id}
                          shot={s}
                          layout="grid"
                          onOpen={openAt}
                          onShare={handleShare}
                          onDelete={handleDelete}
                          onToggleFavorite={handleToggleFavorite}
                        />
                      ))}
                    </div>
                  )}
                  {view === "list" && (
                    <div className="reborn-shots-list">
                      {filtered.map((s) => (
                        <ScreenshotThumb
                          key={s.id}
                          shot={s}
                          layout="list"
                          onOpen={openAt}
                          onShare={handleShare}
                          onDelete={handleDelete}
                          onToggleFavorite={handleToggleFavorite}
                        />
                      ))}
                    </div>
                  )}
                  {view === "detailed" && (
                    <div className="reborn-shots-detailed">
                      {filtered.map((s) => (
                        <ScreenshotThumb
                          key={s.id}
                          shot={s}
                          layout="detailed"
                          onOpen={openAt}
                          onShare={handleShare}
                          onDelete={handleDelete}
                          onToggleFavorite={handleToggleFavorite}
                        />
                      ))}
                    </div>
                  )}

                  <div className="reborn-shots-footer">
                    <div className="reborn-shots-stats">
                      <span>
                        <b>{plural(filtered.length, "capture", "captures")}</b>
                      </span>
                      <span className="opacity-40" aria-hidden>
                        ·
                      </span>
                      <span>
                        <b>{totalSizeMb} Mo</b> au total
                      </span>
                      <span className="opacity-40" aria-hidden>
                        ·
                      </span>
                      <span>
                        <b>{plural(pinnedCount, "favori", "favoris")}</b>
                      </span>
                    </div>
                  </div>
                </>
              )}
            </div>

            <ScreenshotsFilters
              sort={sort}
              setSort={setSort}
              onlyFavorites={onlyFavorites}
              setOnlyFavorites={setOnlyFavorites}
              onReset={reset}
            />
          </div>
        )}
      </div>

      <ScreenshotLightbox
        shot={openShot}
        shots={filtered}
        onClose={() => setOpenShot(null)}
        onPrev={() => navOffset(-1)}
        onNext={() => navOffset(1)}
        onSelect={setOpenShot}
        onShare={handleShare}
        onDelete={handleDelete}
        onToggleFavorite={handleToggleFavorite}
        paused={sharingShot !== null || deletingShot !== null}
      />

      <ShareCaptionModal
        shot={sharingShot}
        busy={busy === sharingShot?.id}
        onCancel={() => setSharingShot(null)}
        onConfirm={confirmShare}
      />

      <Confirmation
        open={deletingShot !== null}
        title="Supprimer cette capture ?"
        onCancel={() => setDeletingShot(null)}
        onConfirm={() => void confirmDelete()}
      >
        {deletingShot && (
          <>
            <div className="reborn-share-preview mb-3" style={shotBackground(deletingShot)} aria-hidden />
            «&nbsp;{deletingShot.title}&nbsp;» sera supprimée de ton {ORDI} pour de bon.
          </>
        )}
      </Confirmation>
    </div>
  );
}
