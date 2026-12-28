// Étape 1 « Toi » (partie HRP), CANDIDATURE_ET_DOUANE.md §2.3. Retirés le 24/10 :
// « Ton expérience du roleplay » et « Pourquoi Reborn ? » (l'oral en jeu les remplace).

import { useId, useState } from "react";
import { Choix } from "../../affiches";
import type { DiscoverySource } from "../../../lib/candidature";
import { useFormulaire } from "../contexte";
import { messageAge, messageTexte } from "../regles";
import { ChampNombre, ChampTexte, Groupe, Segments } from "../ui";

export function OngletVous() {
  const { f, maj, options, montrerErreurs, erreursApi, discord } = useFormulaire();
  const b = options.bornes;
  const l = options.listes;
  const idAge = useId();
  const idSource = useId();
  const [ageQuitte, setAgeQuitte] = useState(false);
  const erreurAge = messageAge(f.playerAge, b.playerAge);
  // Un âge saisi mais hors bornes se signale tout de suite ; un champ vide, à la sortie.
  const ageVisible = erreurAge !== null && (ageQuitte || montrerErreurs || f.playerAge !== "");
  const erreurChoix = (champ: "rpYears" | "narutoKnowledge") =>
    erreursApi[champ] ?? (montrerErreurs && !f[champ] ? "Choisis une réponse." : null);

  return (
    <>
      <p className="cnd-intro">Ici on parle de toi, pas de ton personnage : seule l’équipe whitelist le lit.</p>

      <Groupe
        label="Quel âge as-tu ?"
        htmlFor={idAge}
        ancre="playerAge"
        erreur={erreursApi.playerAge ?? (ageVisible ? erreurAge : null)}
      >
        <ChampNombre
          id={idAge}
          valeur={f.playerAge}
          onChange={(v) => maj("playerAge", v)}
          onBlur={() => setAgeQuitte(true)}
          min={b.playerAge.min}
          max={b.playerAge.max}
          invalide={ageVisible || !!erreursApi.playerAge}
          aDroite={`Reborn accueille les joueurs à partir de ${b.playerAge.min} ans.`}
        />
      </Groupe>

      <Groupe label="Depuis combien de temps fais-tu du roleplay ?" ancre="rpYears" erreur={erreurChoix("rpYears")}>
        <Segments label="Années de roleplay" options={l.rpYears} valeur={f.rpYears} onChange={(v) => maj("rpYears", v)} />
      </Groupe>

      <Groupe label="Ta connaissance de l’univers Naruto" ancre="narutoKnowledge" erreur={erreurChoix("narutoKnowledge")}>
        <Segments
          label="Connaissance de l’univers"
          options={l.narutoKnowledge}
          valeur={f.narutoKnowledge}
          onChange={(v) => maj("narutoKnowledge", v)}
        />
      </Groupe>

      <ChampTexte
        label="Tes disponibilités"
        ancre="availability"
        valeur={f.availability}
        onChange={(v) => maj("availability", v)}
        bornes={b.availability}
        message={messageTexte(f.availability, b.availability)}
        forcer={montrerErreurs}
        erreurApi={erreursApi.availability}
        placeholder="Soirs, week-ends… Ça sert à placer ta douane."
        lignes={2}
      />

      <Groupe
        label="Comment as-tu découvert le serveur ?"
        htmlFor={idSource}
        ancre="discoverySource"
        droite="facultatif"
        erreur={erreursApi.discoverySource ?? null}
      >
        <Choix<DiscoverySource | "">
          id={idSource}
          valeur={f.discoverySource ?? ""}
          options={[{ valeur: "", label: "Pas de réponse" }, ...l.discoverySource.map((o) => ({ valeur: o.valeur, label: o.libelle }))]}
          onChange={(v) => maj("discoverySource", v === "" ? null : v)}
        />
      </Groupe>

      <p className="cnd-ligne">
        <span className="af-champ-nom">Ton Discord</span>
        <span>
          {discord ? (
            <>
              <b>{discord}</b>, lié à ton compte
            </>
          ) : (
            "Aucun compte Discord lié à ce compte Reborn."
          )}
        </span>
      </p>
    </>
  );
}
