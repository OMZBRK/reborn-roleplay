import { useEffect, useState } from "react";
import { Bouton } from "./affiches";
import { EMBLEME } from "./affiches/images";

/** Au-delà, on se demande si le launcher est mort. Une reprise normale prend moins d'une seconde. */
const LONG_MS = 4000;

type Props = {
  /** Cause de la panne, en une phrase ; null tant que la reprise est en cours. */
  panne: string | null;
  onReessayer: () => void;
  onAutreCompte: () => void;
};

// Affiché pendant que App.tsx attend resumeSession() au démarrage. Même image, à la même
// place, que l'ouverture d'index.html (#reborn-preload) : quand React prend le relais,
// rien ne bouge. Les mots viennent dessous, sans déplacer l'emblème.
export function ResumeSplash({ panne, onReessayer, onAutreCompte }: Props) {
  const [long, setLong] = useState(false);
  useEffect(() => {
    if (panne) return;
    setLong(false);
    const id = window.setTimeout(() => setLong(true), LONG_MS);
    return () => window.clearTimeout(id);
  }, [panne]);

  // Portable rouvert avant son Wi-Fi : la reprise repart d'elle-même.
  useEffect(() => {
    if (!panne) return;
    window.addEventListener("online", onReessayer);
    return () => window.removeEventListener("online", onReessayer);
  }, [panne, onReessayer]);

  return (
    <div className="reborn-ouverture" data-panne={panne ? "" : undefined}>
      <img src={EMBLEME.net} alt="" width={132} height={132} />
      <i role="status" aria-label={panne ? undefined : "Reprise de ta session"} />
      <div className="reborn-ouverture-mot">
        {panne ? (
          <>
            <p role="alert">{panne}</p>
            <p>Ton compte reste enregistré.</p>
            <Bouton onClick={onReessayer}>Réessayer</Bouton>
            <Bouton variante="lien" onClick={onAutreCompte}>
              Choisir un autre compte
            </Bouton>
          </>
        ) : (
          long && <p role="status">C’est plus long que d’habitude, encore quelques secondes…</p>
        )}
      </div>
    </div>
  );
}
