import { useEffect, useState } from "react";
import { Loader2, Users } from "lucide-react";
import { useDeuxiemeJeu } from "../../hooks/use-deuxieme-jeu";
import { Bouton, Etat } from "../affiches";

/**
 * « Deuxième jeu » à côté du bouton Jouer, pour l'équipe seulement : la liste des
 * comptes enregistrés, et un clic lance une seconde fenêtre avec celui choisi.
 * Toute la logique est dans hooks/use-deuxieme-jeu.ts (aussi dans le tiroir « Plus »).
 */
export function SecondInstanceButton() {
  const { permis, comptes, enCours, fait, erreur, lancer } = useDeuxiemeJeu();
  const [ouvert, setOuvert] = useState(false);

  // Échap referme la liste des comptes.
  useEffect(() => {
    if (!ouvert) return;
    const touche = (e: KeyboardEvent) => {
      if (e.key === "Escape") setOuvert(false);
    };
    document.addEventListener("keydown", touche);
    return () => document.removeEventListener("keydown", touche);
  }, [ouvert]);

  if (!permis) return null;

  return (
    <div className="flex flex-col items-center gap-2">
      <Bouton icone={Users} aria-expanded={ouvert} onClick={() => setOuvert((v) => !v)}>
        Deuxième jeu
      </Bouton>
      {ouvert && (
        <div role="group" aria-label="Avec quel compte ?" className="flex w-64 flex-col">
          {comptes.length === 0 ? (
            <p className="af-petit">Aucun autre compte enregistré : ajoutes-en un depuis l'écran de connexion.</p>
          ) : (
            comptes.map((c) => (
              <button
                key={c.minecraftUuid}
                type="button"
                className="af-panneau-ligne"
                disabled={enCours !== null}
                onClick={() => void lancer(c).then((ok) => ok && setOuvert(false))}
              >
                <span className="min-w-0 flex-1 truncate">{c.pseudo}</span>
                {enCours === c.minecraftUuid && <Loader2 className="animate-spin" aria-hidden />}
              </button>
            ))
          )}
        </div>
      )}
      {fait && <Etat ton="fait">{fait}</Etat>}
      {erreur && <Etat ton="erreur">{erreur}</Etat>}
    </div>
  );
}
