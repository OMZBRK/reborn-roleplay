// Étape 2 « Personnage » (partie RP), §2.3 et décisions du 24/10.
//
// Q4 : aucun clan à la candidature. Le nom de famille est libre, dans les règles du mod
// (3 à 20 lettres, jamais le nom d'un clan) ; le nom complet s'affiche en grand.
// Q3 : type Ninja / Civil. Q13 : à la création en jeu, prénom et nom de famille pré-remplis
// et modifiables, village et âge verrouillés, sexe libre.

import { useId, useState } from "react";
import { Champ } from "../../affiches";
import { useFormulaire } from "../contexte";
import { messageAgePerso, messageNomFamille, messagePrenom, trancheAge } from "../regles";
import { ChampNombre, Groupe, Segments } from "../ui";

export function OngletPersonnage() {
  const { f, maj, options, montrerErreurs, erreursApi } = useFormulaire();
  const b = options.bornes;
  const l = options.listes;
  const idAge = useId();
  const [prenomQuitte, setPrenomQuitte] = useState(false);
  const [nomQuitte, setNomQuitte] = useState(false);
  const [ageQuitte, setAgeQuitte] = useState(false);

  const erreurPrenom = messagePrenom(f.firstName, b.firstName);
  const prenomVisible = erreurPrenom !== null && (prenomQuitte || montrerErreurs);
  const erreurNom = messageNomFamille(f.lastName, b.lastName, options);
  // Un nom de clan se signale tout de suite (pas seulement à la sortie du champ).
  const nomClan = erreurNom !== null && erreurNom.startsWith("«");
  const nomVisible = erreurNom !== null && (nomQuitte || montrerErreurs || nomClan);
  const erreurAge = messageAgePerso(f.characterAge, b.characterAge);
  const ageVisible = erreurAge !== null && (ageQuitte || montrerErreurs || f.characterAge !== "");
  const tranche = trancheAge(f.characterAge, f.characterType);
  const erreurChoix = (champ: "characterType" | "characterSex") =>
    erreursApi[champ] ?? (montrerErreurs && !f[champ] ? "Choisis une réponse." : null);

  const village = options.villages.find((v) => v.valeur === f.village) ?? null;
  // Nom complet seulement avec des valeurs valides : un nom de clan refusé n'apparaît pas.
  const prenom = erreurPrenom === null ? f.firstName.trim() : null;
  const famille = erreurNom === null ? f.lastName.trim() : null;
  const lettres = (x: { min: number; max: number }) => `${x.min} à ${x.max} lettres`;

  return (
    <>
      <p className="cnd-intro">Qui il est et ce qu’il fait : son apparence se choisit en jeu, à la création.</p>

      <div className="cnd-paire">
        <div data-champ="firstName">
          <Champ
            label="Prénom"
            droite={lettres(b.firstName)}
            aide="Tu pourras encore le changer à la création en jeu."
            erreur={erreursApi.firstName ?? (prenomVisible ? erreurPrenom : null)}
            valeur={f.firstName}
            onChange={(v) => maj("firstName", v)}
            onBlur={() => setPrenomQuitte(true)}
            maxLength={40}
            autoComplete="off"
            spellCheck={false}
          />
        </div>
        <div data-champ="lastName">
          <Champ
            label="Nom de famille"
            droite={lettres(b.lastName)}
            aide="Libre, sauf un nom de clan : ton personnage commence sans clan."
            erreur={erreursApi.lastName ?? (nomVisible ? erreurNom : null)}
            valeur={f.lastName}
            onChange={(v) => maj("lastName", v)}
            onBlur={() => setNomQuitte(true)}
            maxLength={40}
            autoComplete="off"
            spellCheck={false}
          />
        </div>
      </div>

      {(prenom || famille) && (
        <p className="cnd-nom">
          <span>En jeu, il s’appellera</span>
          <b>
            {prenom || "…"} {famille || "…"}
          </b>
          <span>Sans clan{village ? `, ${village.court}` : ""}</span>
        </p>
      )}

      <Groupe
        label="Type de personnage"
        ancre="characterType"
        aide="Un ninja peut aussi avoir un métier ou une boutique ; un civil ne mène pas de missions ninja."
        erreur={erreurChoix("characterType")}
      >
        <Segments
          label="Type de personnage"
          options={l.characterType}
          valeur={f.characterType}
          onChange={(v) => maj("characterType", v)}
        />
      </Groupe>

      <div className="cnd-paire">
        <Groupe label="Sexe" ancre="characterSex" aide="Reste libre à la création en jeu." erreur={erreurChoix("characterSex")}>
          <Segments label="Sexe" options={l.characterSex} valeur={f.characterSex} onChange={(v) => maj("characterSex", v)} />
        </Groupe>

        <Groupe
          label="Âge du personnage"
          htmlFor={idAge}
          ancre="characterAge"
          erreur={erreursApi.characterAge ?? (ageVisible ? erreurAge : null)}
          aide={`Entre ${b.characterAge.min} et ${b.characterAge.max} ans, verrouillé à la création en jeu.`}
        >
          <ChampNombre
            id={idAge}
            valeur={f.characterAge}
            onChange={(v) => maj("characterAge", v)}
            onBlur={() => setAgeQuitte(true)}
            min={b.characterAge.min}
            max={b.characterAge.max}
            invalide={ageVisible || !!erreursApi.characterAge}
            aDroite={tranche}
          />
        </Groupe>
      </div>
    </>
  );
}
