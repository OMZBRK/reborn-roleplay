// Accès aux captures locales + partage social, via les #[tauri::command]
// Rust (`content::screenshots_*` / `content::shots_*`). Le launcher et le
// mod-hud partagent le même dossier de jeu, donc les captures et les favoris
// (`reborn/screenshots-fav.json`) sont communs à la galerie in-game.

import type { CSSProperties } from "react";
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
  return (await invoke<ScreenshotItem[]>("screenshots_list")) ?? [];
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

/** L'image de la capture en fond d'une vignette. */
export function shotBackground(shot: ScreenshotRecord): CSSProperties {
  return { backgroundImage: `url("${shot.src}")` };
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
