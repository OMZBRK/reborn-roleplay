import { useEffect, useState, type ReactNode } from "react";
import { cn } from "../../lib/cn";
import { formatIpcError } from "../../lib/errors";
import { Bouton, Etat } from "../affiches";

// Qui s'en occupe, où ça en est : la bande de cases des tickets (routes/Tickets.tsx) et de
// la candidature (components/whitelist/Suivi.tsx). Chaque information a sa case, avec son
// nom écrit au-dessus. Styles : .out-cases, .out-pave et .out-reprise (affiches/outils.css).

/** Délai de prise en charge au-delà duquel le joueur peut demander une reprise. */
export const REPRISE_APRES_MS = 4 * 60 * 60 * 1000;

/** Les cases d'une bande, séparées par un trait. `className` donne leurs largeurs. */
export function Cases({ className, children }: { className?: string; children: ReactNode }) {
  return <dl className={cn("out-cases", className)}>{children}</dl>;
}

/** Une case : son nom en petit, sa valeur en gros dessous. */
export function Case({ nom, children }: { nom: string; children: ReactNode }) {
  return (
    <div>
      <dt>{nom}</dt>
      <dd>{children}</dd>
    </div>
  );
}

/** Le pavé d'un membre du staff, à l'initiale de son nom : le même dans la case « Pris en
 *  charge par » et à côté de ses messages. */
export function Pave({ nom }: { nom: string | null }) {
  return (
    <span className="out-pave" aria-hidden>
      {(/[\p{L}\p{N}]/u.exec(nom ?? "")?.[0] ?? "S").toUpperCase()}
    </span>
  );
}

/** « 12 min », « 3 h », « 3 h 20 », « 6 jours ». */
function duree(ms: number): string {
  const minutes = Math.max(1, Math.floor(ms / 60_000));
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  if (h === 0) return `${minutes}\u00a0min`;
  if (h >= 48) return `${Math.floor(h / 24)}\u00a0jours`;
  return m > 0 ? `${h}\u00a0h\u00a0${String(m).padStart(2, "0")}` : `${h}\u00a0h`;
}

/** Qui s'en occupe, et depuis quand. Le nom est le pseudo Discord du responsable. */
export function CaseResponsable({
  responsable,
  depuisMs,
  fini = false,
}: {
  responsable: { username: string | null } | null | undefined;
  /** Temps écoulé depuis la prise en charge ; null : pas affiché. */
  depuisMs: number | null;
  /** Plus rien à attendre : « Personne », sans « pour l'instant ». */
  fini?: boolean;
}) {
  return (
    <Case nom="Pris en charge par">
      {responsable ? (
        <span className="out-responsable">
          <Pave nom={responsable.username} />
          <span>
            {responsable.username ?? "Un membre du staff"}
            {depuisMs !== null && <small>depuis {duree(depuisMs)}</small>}
          </span>
        </span>
      ) : fini ? (
        "Personne"
      ) : (
        "Personne pour l’instant"
      )}
    </Case>
  );
}

/** « Demander une reprise » : une ligne à part, en gris, seulement après 4 h. */
export function LigneReprise({
  quoi,
  priseLe,
  possible,
  demander,
}: {
  /** « ton ticket », « ton dossier ». */
  quoi: string;
  /** Date de la prise en charge : une nouvelle efface la réponse à la demande d'avant. */
  priseLe: string | null | undefined;
  possible: boolean;
  demander: () => Promise<void>;
}) {
  const [occupe, setOccupe] = useState(false);
  const [resultat, setResultat] = useState<{ ok: boolean; texte: string } | null>(null);
  useEffect(() => {
    if (priseLe) setResultat(null);
  }, [priseLe]);

  async function envoyer() {
    setOccupe(true);
    setResultat(null);
    try {
      await demander();
      setResultat({ ok: true, texte: `Reprise demandée\u00a0: un autre membre du staff peut maintenant prendre ${quoi}.` });
    } catch (err) {
      setResultat({ ok: false, texte: formatIpcError(err, "Demande de reprise impossible") });
    } finally {
      setOccupe(false);
    }
  }

  const proposer = possible && !resultat?.ok;
  if (!proposer && !resultat) return null;
  return (
    <div className="out-reprise">
      {proposer && (
        <>
          <p>
            Ça n’avance pas{"\u00a0"}? Un autre membre du staff peut reprendre {quoi}.
          </p>
          <Bouton onClick={() => void envoyer()} occupe={occupe}>
            Demander une reprise
          </Bouton>
        </>
      )}
      {resultat && <Etat ton={resultat.ok ? "fait" : "erreur"}>{resultat.texte}</Etat>}
    </div>
  );
}
