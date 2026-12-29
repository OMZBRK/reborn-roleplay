import { useId, useState, type ReactNode } from "react";
import { ChevronDown } from "lucide-react";

export type Pli = {
  id: string;
  titre: ReactNode;
  /** À droite du titre, en petit : d'où vient la ligne. */
  detail?: ReactNode;
  corps: ReactNode;
};

type Props = {
  lignes: readonly Pli[];
  /** Tout est ouvert au départ ; sinon, la première ligne seule. */
  toutOuvert?: boolean;
};

/** Lignes numérotées qui s'ouvrent une par une, plusieurs à la fois si l'on veut. */
export function Accordeon({ lignes, toutOuvert = false }: Props) {
  const base = useId();
  const [choix, setChoix] = useState<Record<string, boolean>>({});
  return (
    <ol className="af-accordeon">
      {lignes.map((l, i) => {
        const ouverte = choix[l.id] ?? (toutOuvert || i === 0);
        const corps = `${base}-${l.id}`;
        return (
          <li key={l.id} data-ouverte={ouverte || undefined}>
            <h2>
              <button
                type="button"
                aria-expanded={ouverte}
                aria-controls={corps}
                onClick={() => setChoix((c) => ({ ...c, [l.id]: !ouverte }))}
              >
                <span className="af-accordeon-numero" aria-hidden>
                  {i + 1}
                </span>
                <span className="af-accordeon-titre">{l.titre}</span>
                {l.detail && <small>{l.detail}</small>}
                <ChevronDown aria-hidden />
              </button>
            </h2>
            <div id={corps} hidden={!ouverte} className="af-accordeon-corps">
              {l.corps}
            </div>
          </li>
        );
      })}
    </ol>
  );
}
