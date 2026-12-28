import { X } from "lucide-react";
import type { SavedAccount } from "../../lib/types";

const RELATIF = new Intl.RelativeTimeFormat("fr", { numeric: "auto" });
const UNITES: [Intl.RelativeTimeFormatUnit, number][] = [
  ["year", 31_536_000],
  ["month", 2_592_000],
  ["week", 604_800],
  ["day", 86_400],
  ["hour", 3_600],
  ["minute", 60],
  ["second", 1],
];

/** « hier », « il y a 3 jours » ; vide si la date est illisible. */
function vu(iso: string): string {
  const s = Math.round((new Date(iso).getTime() - Date.now()) / 1000);
  if (Number.isNaN(s)) return "";
  const [unite, taille] = UNITES.find(([, t]) => Math.abs(s) >= t) ?? ["second", 1];
  return RELATIF.format(Math.round(s / taille), unite);
}

type Props = {
  comptes: SavedAccount[];
  occupe: boolean;
  onChoisir: (compte: SavedAccount) => void;
  onOublier: (compte: SavedAccount) => void;
};

/**
 * Les comptes Microsoft déjà venus ici, à la place du menu : un clic reconnecte.
 * En ajouter un, c'est le bouton principal « Se connecter ».
 */
export function ComptesEnregistres({ comptes, occupe, onChoisir, onOublier }: Props) {
  if (comptes.length === 0) return null;
  return (
    <section className="acc-anciens" aria-labelledby="acc-anciens-titre">
      <h2 id="acc-anciens-titre">Déjà venus ici</h2>
      <ul className="af-defile">
        {comptes.map((c) => {
          const quand = vu(c.lastSeen);
          return (
            <li key={c.pseudo}>
              <button type="button" disabled={occupe} onClick={() => onChoisir(c)} aria-label={`Se reconnecter avec ${c.pseudo}`}>
                <b>{c.pseudo}</b>
                {quand && <small>{quand}</small>}
              </button>
              <button
                type="button"
                className="acc-oublier"
                disabled={occupe}
                onClick={() => onOublier(c)}
                aria-label={`Oublier le compte ${c.pseudo}`}
                title="Oublier ce compte"
              >
                <X aria-hidden />
              </button>
            </li>
          );
        })}
      </ul>
    </section>
  );
}
