import { useEffect, useState } from "react";
import { ChevronDown, Gamepad2, Loader2 } from "lucide-react";
import { useDeuxiemeJeu } from "../../hooks/use-deuxieme-jeu";
import { Etat } from "../affiches";

/** Équipe seulement, dans le menu du compte : une seconde fenêtre de jeu avec un autre compte enregistré. */
export function DeuxiemeJeuMenu() {
  const { permis, comptes, enCours, fait, erreur, lancer } = useDeuxiemeJeu();
  const [deplie, setDeplie] = useState(false);
  useEffect(() => {
    if (fait) setDeplie(false);
  }, [fait]);
  if (!permis) return null;
  return (
    <>
      <button type="button" className="af-panneau-ligne" aria-expanded={deplie} onClick={() => setDeplie((v) => !v)}>
        <Gamepad2 aria-hidden />
        <span>Deuxième jeu</span>
        <ChevronDown aria-hidden className="af-compte-chevron" />
      </button>
      {deplie &&
        (comptes.length === 0 ? (
          <p className="af-petit af-compte-etat">Aucun autre compte enregistré : ajoutes-en un depuis l’écran de connexion.</p>
        ) : (
          <ul className="af-compte-autres af-defile">
            {comptes.map((c) => (
              <li key={c.minecraftUuid}>
                <button type="button" className="af-panneau-ligne" disabled={enCours !== null} onClick={() => void lancer(c)}>
                  <span>{c.pseudo}</span>
                  {enCours === c.minecraftUuid && <Loader2 aria-hidden className="animate-spin" />}
                </button>
              </li>
            ))}
          </ul>
        ))}
      {fait && (
        <Etat ton="fait" className="af-compte-etat">
          {fait}
        </Etat>
      )}
      {erreur && (
        <Etat ton="erreur" className="af-compte-etat">
          {erreur}
        </Etat>
      )}
    </>
  );
}
