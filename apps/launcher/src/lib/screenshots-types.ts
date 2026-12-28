// Une capture affichée par la page. Les données viennent du vrai dossier de jeu
// (commandes Tauri `screenshots_*`, mises en forme par toRecord dans lib/screenshots.ts).

export type ScreenshotRecord = {
  /** Nom du fichier : identifiant, et clé du favori partagée avec le jeu. */
  id: string;
  fileName: string;
  /** Nom sans l'extension. */
  title: string;
  /** Adresse de l'image (convertFileSrc). */
  src: string;
  modifiedMs: number;
  sizeBytes: number;
  /** « 1920 × 1080 », ou null si le fichier ne le dit pas. */
  resolution: string | null;
  pinned: boolean;
};
