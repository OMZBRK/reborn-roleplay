import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { FolderOpen, LayoutGrid, List, RefreshCw, Star } from "lucide-react";
import type { ScreenshotRecord } from "../lib/screenshots-types";
import {
  deleteScreenshot,
  listScreenshots,
  openScreenshotsFolder,
  shareScreenshot,
  toRecord,
  toggleScreenshotFavorite,
} from "../lib/screenshots";
import { cn } from "../lib/cn";
import { compte, poids } from "../lib/moment";
import { formatIpcError } from "../lib/errors";
import { ORDI, selonOs } from "../lib/plateforme";
import { Bouton, Choix, Etat, Message } from "../components/affiches";
import { Confirmation } from "../components/system/Confirmation";
import { Portal } from "../components/system/Portal";
import { ScreenshotLightbox } from "../components/screenshots/ScreenshotLightbox";
import { ScreenshotThumb } from "../components/screenshots/ScreenshotThumb";
import { ShareCaptionModal } from "../components/screenshots/ShareCaptionModal";

// Mes captures : le vrai dossier de captures, par les commandes Tauri
// `screenshots_*` (cf lib/screenshots.ts). Captures et favoris sont partagés
// avec la galerie du jeu (même dossier). Filtre, tri et recherche se font ici.
// Chaque échec affiche la cause réelle renvoyée par le Rust (chemin, erreur
// Windows, réponse de l'API) : page d'erreur et « Réessayer » si la lecture du
// dossier échoue, avis bref pour les actions.

const AVIS_MS = 2600;
const AVIS_ERREUR_MS = 8000;

type Tri = "recentes" | "anciennes" | "lourdes";
const TRIS: { valeur: Tri; label: string }[] = [
  { valeur: "recentes", label: "Plus récentes" },
  { valeur: "anciennes", label: "Plus anciennes" },
  { valeur: "lourdes", label: "Plus lourdes" },
];
const ORDRE: Record<Tri, (a: ScreenshotRecord, b: ScreenshotRecord) => number> = {
  recentes: (a, b) => b.modifiedMs - a.modifiedMs,
  anciennes: (a, b) => a.modifiedMs - b.modifiedMs,
  lourdes: (a, b) => b.sizeBytes - a.sizeBytes,
};

type Props = {
  recherche: string;
  onRecherche: (texte: string) => void;
  /** Au moins une capture est affichée, ou plus aucune. */
  onRemplie: (oui: boolean) => void;
  /** Où poser « Ouvrir le dossier » et « Actualiser » : à droite du titre. */
  zoneBoutons: HTMLElement | null;
};

export function Screenshots({ recherche, onRecherche, onRemplie, zoneBoutons }: Props) {
  const [records, setRecords] = useState<ScreenshotRecord[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [avis, setAvis] = useState<{ texte: string; erreur: boolean } | null>(null);
  const minuterie = useRef<number | undefined>(undefined);

  const [liste, setListe] = useState(false);
  const [tri, setTri] = useState<Tri>("recentes");
  const [favoris, setFavoris] = useState(false);
  const [ouverte, setOuverte] = useState<string | null>(null);
  const [aPartager, setAPartager] = useState<ScreenshotRecord | null>(null);
  const [aSupprimer, setASupprimer] = useState<ScreenshotRecord | null>(null);
  const [erreurPartage, setErreurPartage] = useState<string | null>(null);

  const dire = useCallback((texte: string, erreur = false) => {
    setAvis({ texte, erreur });
    window.clearTimeout(minuterie.current);
    minuterie.current = window.setTimeout(() => setAvis(null), erreur ? AVIS_ERREUR_MS : AVIS_MS);
  }, []);
  useEffect(() => () => window.clearTimeout(minuterie.current), []);

  // Captures affichées au moment d'une actualisation ratée (cf reload).
  const nbCaptures = useRef(0);
  useEffect(() => {
    nbCaptures.current = records.length;
    onRemplie(records.length > 0);
  }, [records, onRemplie]);

  const reload = useCallback(async () => {
    setLoading(true);
    try {
      setRecords((await listScreenshots()).map(toRecord));
      setLoadError(null);
    } catch (e) {
      const cause = formatIpcError(e);
      setLoadError(cause);
      // Des captures déjà affichées restent visibles : simple avis. Sans
      // elles, l'erreur prend la page, une seule fois.
      if (nbCaptures.current > 0) dire(cause, true);
    } finally {
      setLoading(false);
    }
  }, [dire]);

  useEffect(() => {
    void reload();
  }, [reload]);

  const visibles = useMemo(() => {
    const q = recherche.trim().toLowerCase();
    return records
      .filter((s) => (!favoris || s.pinned) && (!q || s.title.toLowerCase().includes(q)))
      .sort(ORDRE[tri]);
  }, [records, recherche, tri, favoris]);

  const nbFavoris = records.filter((s) => s.pinned).length;
  const capture = records.find((s) => s.id === ouverte) ?? null;

  function avancer(pas: number) {
    const i = visibles.findIndex((s) => s.id === ouverte);
    if (i >= 0) setOuverte(visibles[(i + pas + visibles.length) % visibles.length].id);
  }

  // ── Actions ────────────────────────────────────────────────────────

  async function basculerFavori(shot: ScreenshotRecord) {
    // Tout de suite à l'écran, puis sur le disque.
    setRecords((rs) => rs.map((r) => (r.id === shot.id ? { ...r, pinned: !r.pinned } : r)));
    try {
      await toggleScreenshotFavorite(shot.fileName);
    } catch (e) {
      dire(formatIpcError(e, "Favori non enregistré"), true);
      void reload(); // le disque fait foi
    }
  }

  async function supprimer() {
    const shot = aSupprimer;
    if (!shot) return;
    setASupprimer(null);
    setBusy(true);
    try {
      await deleteScreenshot(shot.fileName);
      setRecords((rs) => rs.filter((r) => r.id !== shot.id));
      setOuverte((id) => (id === shot.id ? null : id));
      dire("Capture supprimée");
    } catch (e) {
      dire(formatIpcError(e, `Impossible de supprimer «\u00a0${shot.title}\u00a0»`), true);
    } finally {
      setBusy(false);
    }
  }

  async function partager(legende: string) {
    const shot = aPartager;
    if (!shot) return;
    setBusy(true);
    setErreurPartage(null);
    try {
      await shareScreenshot(shot.fileName, legende || undefined);
      dire("Capture partagée avec la communauté");
      setAPartager(null);
    } catch (e) {
      setErreurPartage(formatIpcError(e, "Partage impossible"));
    } finally {
      setBusy(false);
    }
  }

  async function ouvrirDossier() {
    try {
      await openScreenshotsFolder();
    } catch (e) {
      dire(formatIpcError(e, "Impossible d’ouvrir le dossier des captures"), true);
    }
  }

  const gestes = {
    onOuvrir: (s: ScreenshotRecord) => setOuverte(s.id),
    onFavori: (s: ScreenshotRecord) => void basculerFavori(s),
    onPartager: (s: ScreenshotRecord) => {
      setErreurPartage(null);
      setAPartager(s);
    },
    onSupprimer: setASupprimer,
  };

  let contenu;
  if (records.length === 0) {
    contenu = loading ? (
      <Etat ton="attente">Lecture des captures…</Etat>
    ) : loadError ? (
      <Message
        erreur
        titre="Les captures n’ont pas pu être lues"
        actions={
          <Bouton icone={RefreshCw} onClick={() => void reload()}>
            Réessayer
          </Bouton>
        }
      >
        {loadError}
      </Message>
    ) : (
      <Message titre="Aucune capture pour l’instant">
        {/* Mac : F2 seul règle la luminosité de l'écran. */}
        Appuie sur <kbd className="af-touche">{selonOs("F2", "Fn + F2")}</kbd> en jeu{"\u00a0"}: ta capture arrive ici.
      </Message>
    );
  } else {
    contenu = (
      <>
        <div className="out-barre">
          <p>
            {compte(visibles.length, "capture")}, {poids(visibles.reduce((n, s) => n + s.sizeBytes, 0))}
          </p>
          <div>
            <button type="button" className="out-mot" aria-pressed={favoris} onClick={() => setFavoris((v) => !v)}>
              <Star aria-hidden />
              {compte(nbFavoris, "favori")}
            </button>
            <Choix etiquette="Trier les captures" valeur={tri} options={TRIS} onChange={setTri} />
            <span className="out-vues" role="group" aria-label="Affichage">
              <button type="button" aria-pressed={!liste} aria-label="En grille" title="En grille" onClick={() => setListe(false)}>
                <LayoutGrid aria-hidden />
              </button>
              <button type="button" aria-pressed={liste} aria-label="En liste" title="En liste" onClick={() => setListe(true)}>
                <List aria-hidden />
              </button>
            </span>
          </div>
        </div>
        {visibles.length === 0 ? (
          <Message
            titre="Aucune capture trouvée"
            actions={
              <Bouton
                onClick={() => {
                  onRecherche("");
                  setTri("recentes");
                  setFavoris(false);
                }}
              >
                Tout afficher
              </Bouton>
            }
          >
            Change ta recherche ou retire le filtre des favoris.
          </Message>
        ) : (
          <ul className={liste ? "out-rangees" : "out-mur"} aria-busy={busy || undefined}>
            {visibles.map((s) => (
              <ScreenshotThumb key={s.id} shot={s} liste={liste} {...gestes} />
            ))}
          </ul>
        )}
      </>
    );
  }

  return (
    <>
      {zoneBoutons &&
        createPortal(
          <>
            <Bouton icone={FolderOpen} onClick={() => void ouvrirDossier()}>
              Ouvrir le dossier
            </Bouton>
            <Bouton icone={RefreshCw} occupe={loading} onClick={() => void reload()}>
              Actualiser
            </Bouton>
          </>,
          zoneBoutons,
        )}
      {contenu}

      <ScreenshotLightbox
        shot={capture}
        shots={visibles}
        onFermer={() => setOuverte(null)}
        onAvancer={avancer}
        onChoisir={setOuverte}
        enPause={aPartager !== null || aSupprimer !== null}
        {...gestes}
      />
      <ShareCaptionModal
        shot={aPartager}
        busy={busy}
        erreur={erreurPartage}
        onCancel={() => setAPartager(null)}
        onConfirm={(legende) => void partager(legende)}
      />
      <Confirmation
        open={aSupprimer !== null}
        title={"Supprimer cette capture\u00a0?"}
        onCancel={() => setASupprimer(null)}
        onConfirm={() => void supprimer()}
      >
        {aSupprimer && (
          <>
            <img src={aSupprimer.src} alt="" decoding="async" className="out-apercu" />
            «&nbsp;{aSupprimer.title}&nbsp;» sera supprimée de ton {ORDI} pour de bon.
          </>
        )}
      </Confirmation>
      {/* Toujours présent, vide au repos : la région doit exister avant le
          message pour être lue. Au-dessus de la visionneuse. */}
      <Portal>
        <div role="status" className={cn(avis && "af-avis out-avis", avis?.erreur && "out-avis--erreur")}>
          {avis?.texte}
        </div>
      </Portal>
    </>
  );
}
