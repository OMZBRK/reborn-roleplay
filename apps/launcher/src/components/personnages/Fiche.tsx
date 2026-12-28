// La fiche complète d'un personnage, en lecture seule : tout ce que l'API sait de lui,
// et son dossier d'entrée s'il vient de la candidature.

import { useState, type ReactNode } from "react";
import { LIBELLE_SEXE, LIBELLE_TYPE, type PersonnageCompte } from "../../lib/personnages";
import { Bouton, Modale } from "../affiches";
import { dateDe, dateJour, dernierePartie, memeJour, tempsDeJeu, texteBrut } from "./format";
import { grade, nomComplet } from "./identite";
import { Numero } from "./Numero";

/** « Validé à la douane le 18/12/2026, créé le soir même. » */
export function origine(perso: PersonnageCompte): string {
  const cree = dateDe(perso.createdAt);
  const creeLe = cree ? `créé le ${dateJour(cree)}` : null;
  if (perso.dossier) {
    const douane = dateDe(perso.dossier.oralDecidedAt);
    if (!douane) return ["Repris de ta candidature", creeLe].filter(Boolean).join(", ") + ".";
    // Les séances de douane ont lieu le soir : création dans la foulée.
    const quand = cree && memeJour(cree, douane) ? (cree.getHours() >= 18 ? "créé le soir même" : "créé le jour même") : creeLe;
    return [`Validé à la douane le ${dateJour(douane)}`, quand].filter(Boolean).join(", ") + ".";
  }
  if (cree) return `Créé en jeu le ${dateJour(cree)}.`;
  const suivi = dateDe(perso.playMinutesSince);
  return suivi ? `Création non datée, suivi depuis le ${dateJour(suivi)}.` : "Création en jeu non datée.";
}

function Ligne({ terme, children }: { terme: string; children: ReactNode }) {
  return (
    <div>
      <dt>{terme}</dt>
      <dd>{children}</dd>
    </div>
  );
}

/** Texte du dossier, replié à trois lignes s'il est long. */
function Recit({ titre, texte }: { titre: string; texte: string }) {
  const [ouvert, setOuvert] = useState(false);
  const long = texte.length > 230 || texte.split("\n").length > 3;
  return (
    <section>
      <h3 className="cnd-sous-titre">{titre}</h3>
      <p data-replie={(long && !ouvert) || undefined}>{texte}</p>
      {long && (
        <Bouton variante="lien" onClick={() => setOuvert((v) => !v)} aria-expanded={ouvert}>
          {ouvert ? "Replier" : "Lire la suite"}
        </Bouton>
      )}
    </section>
  );
}

export function FichePersonnage({ perso, ouverte, onFermer }: { perso: PersonnageCompte; ouverte: boolean; onFermer: () => void }) {
  const vu = dateDe(perso.lastSeenAt);
  const depuis = dateDe(perso.playMinutesSince);
  const histoire = perso.dossier ? texteBrut(perso.dossier.history) : "";
  const objectifs = perso.dossier ? texteBrut(perso.dossier.objectives) : "";
  const rang = grade(perso);
  return (
    <Modale
      ouverte={ouverte}
      onFermer={onFermer}
      titre={nomComplet(perso)}
      large
      className="cnd-recit"
      actions={
        <Bouton variante="second" onClick={onFermer}>
          Fermer
        </Bouton>
      }
    >
      <p>{origine(perso)}</p>
      <dl className="cnd-fiche">
        <Ligne terme="Village">{perso.village ?? "Inconnu"}</Ligne>
        <Ligne terme="Clan">
          {perso.clan ?? "Sans clan"}
          {perso.clan && <small>rejoint en jeu, lors d’une session de clan</small>}
        </Ligne>
        <Ligne terme="Type">{LIBELLE_TYPE[perso.type]}</Ligne>
        {rang && <Ligne terme="Grade">{rang}</Ligne>}
        {perso.age !== null && <Ligne terme="Âge">{perso.age} ans</Ligne>}
        {perso.sex && <Ligne terme="Sexe">{LIBELLE_SEXE[perso.sex]}</Ligne>}
        <Ligne terme="Temps de jeu">
          {tempsDeJeu(perso.playMinutes)}
          {depuis && <small>depuis le {dateJour(depuis)}</small>}
        </Ligne>
        <Ligne terme="Dernière partie">{vu ? dernierePartie(vu) : "Pas encore"}</Ligne>
        <Ligne terme="N° de personnage">
          <Numero numero={perso.playerNumber} />
        </Ligne>
      </dl>
      {histoire && <Recit titre="Histoire" texte={histoire} />}
      {objectifs && <Recit titre="Objectifs" texte={objectifs} />}
      {perso.dossier && !histoire && !objectifs && <p>Ton dossier d’entrée ne contient pas de texte.</p>}
      {!perso.dossier && <p>Il n’est pas issu de ta candidature, il n’a donc pas de dossier d’entrée.</p>}
      <p>
        Pour corriger un nom, un village ou un âge,{" "}
        <Bouton variante="lien" to="/tickets">
          ouvre un ticket
        </Bouton>{" "}
        avec le N°.
      </p>
    </Modale>
  );
}
