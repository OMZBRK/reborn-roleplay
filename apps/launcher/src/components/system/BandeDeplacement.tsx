import { estMac } from "../../lib/plateforme";

// Mac : un voile plein écran couvre la bande de déplacement d'App.tsx. Sans
// celle-ci, impossible d'écarter la fenêtre pour voir le Finder. À poser dans
// le voile : z négatif, donc au-dessus de son fond mais sous tout son contenu,
// aucun bouton n'est couvert. Un clic dessus ne ferme pas le voile.
// Rien sous Windows : la bande d'App.tsx y agit à travers les voiles.
export function BandeDeplacement() {
  if (!estMac) return null;
  return (
    <div
      className="absolute inset-x-0 top-0 -z-10 h-11"
      data-tauri-drag-region=""
      onClick={(e) => e.stopPropagation()}
    />
  );
}
