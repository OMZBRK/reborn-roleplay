// Accès aux captures locales + partage social, via les #[tauri::command]
// Rust (`content::screenshots_*` / `content::shots_*`). Le launcher et le
// mod-hud partagent le même dossier de jeu, donc les captures et les favoris
// (`reborn/screenshots-fav.json`) sont communs à la galerie in-game.

import { convertFileSrc } from "@tauri-apps/api/core";
import { invoke } from "./tauri";
import type { ScreenshotRecord } from "./screenshots-types";

// ── Types miroir des structs Rust ────────────────────────────────────

export type ScreenshotItem = {
  fileName: string;
  path: string;
  modifiedMs: number;
  sizeBytes: number;
  width: number | null;
  height: number | null;
  favorite: boolean;
  /** Vignette déjà faite (chemin) ; absente, on la demande. */
  thumbnail?: string | null;
};

export type ShotAuthor = {
  id: string;
  name: string;
  avatarUrl: string | null;
};

export type ShotView = {
  id: string;
  url: string;
  caption: string | null;
  width: number | null;
  height: number | null;
  likeCount: number;
  likedByMe: boolean;
  createdAt: string;
  author: ShotAuthor;
};

export type ShotFeed = { items: ShotView[]; nextCursor: string | null };

// ── Commandes ────────────────────────────────────────────────────────

export async function listScreenshots(): Promise<ScreenshotItem[]> {
  const items = (await invoke<ScreenshotItem[]>("screenshots_list", { nette: nette() })) ?? [];
  // Repartir de ce que dit le disque : « Actualiser » redonne sa chance à une
  // vignette ratée, et oublie celles des captures disparues.
  vignettes.clear();
  for (const i of items) if (i.thumbnail) vignettes.set(cleVignette(i), convertFileSrc(i.thumbnail));
  return items;
}

export async function openScreenshotsFolder(): Promise<void> {
  await invoke("screenshots_open_folder");
}

export async function toggleScreenshotFavorite(
  fileName: string,
): Promise<string[]> {
  return (
    (await invoke<string[]>("screenshots_toggle_favorite", { fileName })) ?? []
  );
}

export async function deleteScreenshot(fileName: string): Promise<void> {
  await invoke("screenshots_delete", { fileName });
}

export async function shareScreenshot(
  fileName: string,
  caption?: string,
): Promise<ShotView> {
  return invoke<ShotView>("screenshots_share", { fileName, caption });
}

export type PendingSharesResult = { shared: number; failed: number };

/**
 * Traite la file de partages déposée par le mod in-game (bouton « Partager »
 * de la galerie du jeu) : upload chaque capture en attente vers /v1/shots.
 * À appeler à l'ouverture du feed.
 */
export async function processPendingShares(): Promise<PendingSharesResult> {
  return (
    (await invoke<PendingSharesResult>("screenshots_process_pending_shares")) ?? {
      shared: 0,
      failed: 0,
    }
  );
}

export async function fetchShotFeed(cursor?: string): Promise<ShotFeed> {
  return (
    (await invoke<ShotFeed>("shots_feed", { cursor })) ?? {
      items: [],
      nextCursor: null,
    }
  );
}

export async function toggleShotLike(
  shotId: string,
): Promise<{ liked: boolean; likeCount: number }> {
  return invoke("shots_toggle_like", { shotId });
}

// ── Vignettes ────────────────────────────────────────────────────────
// Une capture affichée prend 8 à 15 Mo : les cartes montrent une copie de
// 640 px, fabriquée par le Rust à la première visite puis gardée sur le disque.

type Fichier = Pick<ScreenshotItem, "fileName" | "modifiedMs" | "sizeBytes">;

/** Désigne une capture et son contenu : un fichier remplacé change de clé. */
export const cleVignette = (f: Fichier): string => `${f.fileName}|${f.modifiedMs}|${f.sizeBytes}`;

/** Au-dessus de 175 % (Mac, écrans 4K), une vignette de 640 px serait floue dans
 *  une carte de 206 px de haut : on en demande une plus grande. */
const nette = (): boolean => window.devicePixelRatio > 1.75;

/** Adresse de chaque vignette connue ; null : pas de vignette possible. */
const vignettes = new Map<string, string | null>();
const demandes = new Set<{ shot: ScreenshotRecord; recevoir: (src: string) => void }>();
let atelierOccupe = false;

/**
 * Donne l'image à montrer dans une carte : la vignette, ou l'original s'il n'y
 * en a pas. Une seule fabrication à la fois. La fonction rendue annule la
 * demande : une carte déjà loin ne doit pas faire attendre celles qu'on voit.
 */
export function demanderVignette(shot: ScreenshotRecord, recevoir: (src: string) => void): () => void {
  const connue = vignettes.get(cleVignette(shot));
  if (connue !== undefined) {
    recevoir(connue ?? shot.src);
    return () => {};
  }
  const demande = { shot, recevoir };
  demandes.add(demande);
  void fabriquer();
  return () => demandes.delete(demande);
}

/** Les dernières vignettes montrées. Sans personne pour tenir une image, le
 *  navigateur en refait une copie en mémoire à chaque retour de la carte à
 *  l'écran, et la page grossit à chaque défilement. */
const tenues = new Map<string, HTMLImageElement>();
const TENUES_MAX = 60;

/** À appeler quand la vignette vient de s'afficher. */
export function tenirVignette(src: string): void {
  const image = tenues.get(src) ?? new Image();
  image.src ||= src;
  tenues.delete(src);
  tenues.set(src, image);
  for (const vieille of tenues.keys()) {
    if (tenues.size <= TENUES_MAX) break;
    tenues.delete(vieille);
  }
}

/** La vignette ne s'affiche pas (fichier effacé, abîmé) : l'original la remplace. */
export function renoncerVignette(shot: ScreenshotRecord): string {
  vignettes.set(cleVignette(shot), null);
  return shot.src;
}

async function fabriquer(): Promise<void> {
  if (atelierOccupe) return;
  atelierOccupe = true;
  for (const demande of demandes) {
    const { shot, recevoir } = demande;
    const cle = cleVignette(shot);
    if (!vignettes.has(cle)) {
      const chemin = await invoke<string | null>("screenshots_thumbnail", { fileName: shot.fileName, nette: nette() }).catch(
        (e: unknown) => void console.warn("[captures] pas de vignette, l’original la remplace :", e),
      );
      vignettes.set(cle, chemin ? convertFileSrc(chemin) : null);
    }
    // Absente de la file : annulée pendant la fabrication.
    if (demandes.delete(demande)) recevoir(vignettes.get(cle) ?? shot.src);
  }
  atelierOccupe = false;
}

/** Fichier du disque → capture affichée. */
export function toRecord(item: ScreenshotItem): ScreenshotRecord {
  return {
    id: item.fileName,
    fileName: item.fileName,
    title: item.fileName.replace(/\.(png|jpe?g)$/i, ""),
    src: convertFileSrc(item.path),
    modifiedMs: item.modifiedMs,
    sizeBytes: item.sizeBytes,
    resolution: item.width && item.height ? `${item.width} × ${item.height}` : null,
    pinned: item.favorite,
  };
}
