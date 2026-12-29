import { Share2, Star, Trash2 } from "lucide-react";
import type { ScreenshotRecord } from "../../lib/screenshots-types";
import { moment, poids } from "../../lib/moment";
import { Bouton } from "../affiches";
import type { GestesCapture } from "./ScreenshotThumb";
import { Vignette } from "./Vignette";
import { Visionneuse } from "./Visionneuse";

type Props = Omit<GestesCapture, "onOuvrir"> & {
  shot: ScreenshotRecord | null;
  shots: ScreenshotRecord[];
  onFermer: () => void;
  onAvancer: (pas: number) => void;
  onChoisir: (id: string) => void;
  enPause: boolean;
};

/** Vignettes montrées sous l'image, centrées sur celle qui est ouverte. */
const BANDE = 9;

/** Une de ses captures en grand : favori, partage, suppression, et les voisines sous l'image. */
export function ScreenshotLightbox({ shot, shots, onFermer, onAvancer, onChoisir, onFavori, onPartager, onSupprimer, enPause }: Props) {
  if (!shot) return null;
  const quand = moment(new Date(shot.modifiedMs));
  const index = shots.findIndex((s) => s.id === shot.id);
  const debut = Math.max(0, Math.min(index - Math.floor(BANDE / 2), shots.length - BANDE));

  return (
    <Visionneuse
      etiquette={`Capture, ${quand}`}
      src={shot.src}
      alt={`Capture, ${quand}`}
      onFermer={onFermer}
      onAvancer={shots.length > 1 && index >= 0 ? onAvancer : undefined}
      enPause={enPause}
    >
      <div className="out-vue-texte">
        <p className="out-vue-titre">{quand}</p>
        <small>
          {[shot.title, shot.resolution, poids(shot.sizeBytes)].filter(Boolean).join(", ")}
          {index >= 0 && shots.length > 1 && `. ${index + 1} sur ${shots.length}`}
        </small>
      </div>
      {shots.length > 1 && (
        <div className="out-vue-bande">
          {shots.slice(debut, debut + BANDE).map((s) => (
            <button
              key={s.id}
              type="button"
              aria-label={`Capture, ${moment(new Date(s.modifiedMs))}`}
              aria-current={s.id === shot.id ? "true" : undefined}
              onClick={() => onChoisir(s.id)}
            >
              <Vignette shot={s} />
            </button>
          ))}
        </div>
      )}
      <div className="af-actions">
        <button type="button" className="out-mot" aria-pressed={shot.pinned} onClick={() => onFavori(shot)}>
          <Star aria-hidden />
          Favori
        </button>
        <Bouton variante="lien" icone={Trash2} onClick={() => onSupprimer(shot)}>
          Supprimer
        </Bouton>
        <Bouton icone={Share2} onClick={() => onPartager(shot)}>
          Partager
        </Bouton>
      </div>
    </Visionneuse>
  );
}
