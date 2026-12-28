import { Share2, Star, Trash2 } from "lucide-react";
import type { ScreenshotRecord } from "../../lib/screenshots-types";
import { useFondCapture } from "../../hooks/use-fond-capture";
import { moment, poids } from "../../lib/moment";

export type GestesCapture = {
  onOuvrir: (shot: ScreenshotRecord) => void;
  onFavori: (shot: ScreenshotRecord) => void;
  onPartager: (shot: ScreenshotRecord) => void;
  onSupprimer: (shot: ScreenshotRecord) => void;
};

type Props = GestesCapture & {
  shot: ScreenshotRecord;
  /** En liste : une ligne par capture, avec ses informations et ses gestes. */
  liste: boolean;
};

/** Une capture, en grille ou en ligne. L'image et les gestes sont des boutons frères, tous atteints au clavier. */
export function ScreenshotThumb({ shot, liste, onOuvrir, onFavori, onPartager, onSupprimer }: Props) {
  const fond = useFondCapture(shot);
  const quand = moment(new Date(shot.modifiedMs));

  const image = (
    <button
      type="button"
      ref={fond.ref}
      className="out-vignette-image"
      style={fond.style}
      aria-label={`Ouvrir la capture, ${quand}`}
      onClick={() => onOuvrir(shot)}
    >
      {!liste && <span>{quand}</span>}
    </button>
  );
  const etoile = (
    <button
      type="button"
      className="out-geste out-geste--etoile"
      aria-pressed={shot.pinned}
      aria-label={`Favori, capture ${quand}`}
      title={shot.pinned ? "Retirer des favoris" : "Mettre en favori"}
      onClick={() => onFavori(shot)}
    >
      <Star aria-hidden />
    </button>
  );

  if (!liste) {
    return (
      <li className="out-vignette">
        {image}
        {etoile}
      </li>
    );
  }
  return (
    <li className="out-rangee">
      {image}
      <span className="out-rangee-nom">
        {quand}
        <small>{shot.title}</small>
      </span>
      <span>{shot.resolution}</span>
      <span>{poids(shot.sizeBytes)}</span>
      <span className="out-rangee-gestes">
        {etoile}
        <button type="button" className="out-geste" aria-label={`Partager la capture, ${quand}`} title="Partager" onClick={() => onPartager(shot)}>
          <Share2 aria-hidden />
        </button>
        <button type="button" className="out-geste" aria-label={`Supprimer la capture, ${quand}`} title="Supprimer" onClick={() => onSupprimer(shot)}>
          <Trash2 aria-hidden />
        </button>
      </span>
    </li>
  );
}
