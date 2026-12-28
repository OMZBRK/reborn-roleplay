import { useEffect, useRef, useState } from "react";
import { useDeuxiemeJeu } from "../../hooks/use-deuxieme-jeu";
import { Avis, Bouton, Etat, LignePanneau, Panneau } from "../affiches";

const AVIS_MS = 5_000;

/**
 * « Deuxième jeu », à côté d'« Arrêter le jeu », pour l'équipe seulement : la liste des
 * comptes enregistrés, et un clic lance une seconde fenêtre avec celui choisi.
 * Toute la logique est dans hooks/use-deuxieme-jeu.ts (aussi dans le tiroir « Plus »).
 */
export function DeuxiemeJeu() {
  const { permis, comptes, enCours, fait, erreur, lancer } = useDeuxiemeJeu();
  const [ouvert, setOuvert] = useState(false);
  const [avis, setAvis] = useState(false);
  const bouton = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    if (!avis) return;
    const id = window.setTimeout(() => setAvis(false), AVIS_MS);
    return () => window.clearTimeout(id);
  }, [avis]);

  if (!permis) return null;
  return (
    <span className="acc-deuxieme">
      <Bouton
        ref={bouton}
        variante="lien"
        aria-expanded={ouvert}
        aria-controls="acc-comptes"
        onClick={() => setOuvert((v) => !v)}
      >
        Deuxième jeu
      </Bouton>
      <Panneau
        id="acc-comptes"
        etiquette="Avec quel compte ?"
        ouvert={ouvert}
        onFermer={() => setOuvert(false)}
        declencheur={bouton}
        className="acc-comptes"
      >
        <p className="af-petit">Avec quel compte ?</p>
        {comptes.length === 0 ? (
          <LignePanneau>Aucun autre compte enregistré : ajoutes-en un depuis l’écran de connexion.</LignePanneau>
        ) : (
          comptes.map((c) => (
            <LignePanneau
              key={c.minecraftUuid}
              disabled={enCours !== null}
              detail={enCours === c.minecraftUuid ? "Lancement…" : undefined}
              onClick={() =>
                void lancer(c).then((ok) => {
                  if (!ok) return;
                  setOuvert(false);
                  setAvis(true);
                })
              }
            >
              {c.pseudo}
            </LignePanneau>
          ))
        )}
        {erreur && <Etat ton="erreur">{erreur}</Etat>}
      </Panneau>
      {avis && fait && <Avis>{fait}</Avis>}
    </span>
  );
}
