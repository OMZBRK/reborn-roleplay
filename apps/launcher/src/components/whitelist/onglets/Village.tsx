// Étape 3 « Village » (partie RP), §2.3 et décision Q4 du 24/10.
//
// Le village est le seul choix de faction : liste fermée de l'API (six villages, Déserteur
// exclu, comme en jeu), avec les vrais emblèmes du mod ; verrouillé à la création en jeu
// (Q13). Aucun choix de clan : tous se rejoignent en jeu, lors des sessions de clan
// annoncées sur le Discord. Ceux du village choisi sont montrés pour information.

import { AlertCircle } from "lucide-react";
import { useFormulaire } from "../contexte";
import { HABILLAGE_CLANS, HABILLAGE_VILLAGES } from "../villages";
import { Emblem, tabRadio, toucheRadio } from "../ui";

export function OngletVillage() {
  const { f, maj, options, montrerErreurs, erreursApi } = useFormulaire();
  const village = options.villages.find((v) => v.valeur === f.village) ?? null;
  const clans = options.clans.filter((c) => c.village === f.village);
  const erreur = erreursApi.village ?? (montrerErreurs && !f.village ? "Choisis ton village." : null);

  return (
    <>
      <p className="cnd-intro">Ton personnage naît dans l’un des six villages, et ce choix ne change plus ensuite.</p>

      <div className="af-champ" data-champ="village">
        <div className="cnd-villages" role="radiogroup" aria-label="Village" onKeyDown={toucheRadio}>
          {options.villages.map((v, i) => {
            const choisi = f.village === v.valeur;
            const habillage = HABILLAGE_VILLAGES[v.valeur];
            return (
              <button
                key={v.valeur}
                type="button"
                role="radio"
                aria-checked={choisi}
                tabIndex={tabRadio(choisi, village === null, i)}
                title={v.pays}
                onClick={() => {
                  if (!choisi) maj("village", v.valeur);
                }}
              >
                <Emblem src={habillage?.emblem} taille={46} />
                <span>
                  <strong>{v.court}</strong>
                  {habillage && <small>{habillage.description}</small>}
                </span>
              </button>
            );
          })}
        </div>
        {erreur && (
          <p className="af-champ-erreur" role="alert">
            <AlertCircle aria-hidden />
            <span>{erreur}</span>
          </p>
        )}
      </div>

      <h2 className="cnd-sous-titre">Et le clan ?</h2>
      <p className="cnd-mot">
        Tu commences sans clan : on en rejoint un en jeu, pendant les sessions annoncées sur le Discord. Les organisations
        (ANBU, Akatsuki…) se rejoignent aussi en jeu.
      </p>
      {village && (
        <>
          <p className="cnd-mot">
            {clans.length > 0 ? `Pour information, les clans de ${village.court} :` : `Pas de clan à ${village.court} pour l’instant.`}
          </p>
          {clans.length > 0 && (
            <ul className="cnd-clans" aria-label={`Clans de ${village.court}`}>
              {clans.map((c) => {
                const habillage = HABILLAGE_CLANS[c.nom];
                return (
                  <li key={c.nom} title={habillage?.trait}>
                    <Emblem src={habillage?.emblem} taille={22} />
                    {c.nom}
                  </li>
                );
              })}
            </ul>
          )}
        </>
      )}
    </>
  );
}
