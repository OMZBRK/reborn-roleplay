// Le système du joueur : Windows (par défaut) ou Mac. Seul endroit du front
// qui pose la question ; le Rust a son propre test (cfg target_os).
//
// Un texte qui parle de l'ordinateur, d'un raccourci ou d'un réglage du
// système passe par selonOs() ou par une des constantes ci-dessous : la
// version Windows reste écrite à côté de la version Mac.
//
// À son chargement (App.tsx, donc avant le premier rendu), ce module pose
// aussi data-os="mac" sur <html>, pour les règles CSS propres au Mac.

const racine = typeof document === "undefined" ? null : document.documentElement;

/** Vrai sur un Mac. data-os passe d'abord : le mode démo (&os=mac) l'écrit. */
export const estMac: boolean =
  racine?.dataset.os === "mac" || (typeof navigator !== "undefined" && /Macintosh/.test(navigator.userAgent));

if (estMac && racine) racine.dataset.os = "mac";

/** La valeur Windows, ou la valeur Mac. */
export function selonOs<T>(windows: T, mac: T): T {
  return estMac ? mac : windows;
}

/** « ce PC » / « ce Mac ». */
export const ORDI = selonOs("PC", "Mac");

/** Touche des raccourcis affichés : « Ctrl+F » / « Cmd+F ». */
export const TOUCHE = selonOs("Ctrl", "Cmd");

/** « Afficher dans l'explorateur » / « Afficher dans le Finder ». */
export const EXPLORATEUR = selonOs("l'explorateur", "le Finder");
