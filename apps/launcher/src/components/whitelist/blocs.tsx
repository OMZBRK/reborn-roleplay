// Blocs communs du suivi et de la douane : le parcours en lignes (date, étape, détail), la
// note du staff, la convocation.

import type { ReactNode } from "react";
import { insecables } from "../../lib/texte";
import { heure } from "./format";

export type EtapeParcours = {
  /** « 28 novembre » ; absente tant que l'étape n'a pas eu lieu, ou si l'API ne la date pas. */
  date?: string | null;
  nom: string;
  detail?: ReactNode;
  etat: "fait" | "ici" | "suite";
};

/** Le chemin jusqu'à l'entrée, une ligne par étape ; le tiret rouge marque celle en cours. */
export function Parcours({ etapes }: { etapes: EtapeParcours[] }) {
  return (
    <ol className="cnd-parcours" aria-label="Ton parcours">
      {etapes.map((e) => (
        <li key={e.nom} data-etat={e.etat} aria-current={e.etat === "ici" ? "step" : undefined}>
          <span>{e.date}</span>
          <strong>{e.nom}</strong>
          <span>{e.detail}</span>
        </li>
      ))}
    </ol>
  );
}

/** Ce que le staff a écrit, avec son nom. */
export function NoteStaff({ qui, texte }: { qui: string; texte: string }) {
  return (
    <blockquote className="cnd-note">
      <p>{insecables(texte)}</p>
      <footer>{qui}</footer>
    </blockquote>
  );
}

/** Convocation, fenêtre d'entrée (H − 15 min à H + 30 min, réglages de l'API) et rappel. */
export function Convocation({ convocation, ouvre, ferme }: { convocation: Date; ouvre: Date; ferme: Date }) {
  return (
    <dl className="cnd-fiche">
      <div>
        <dt>Convocation</dt>
        <dd>{heure(convocation)}</dd>
      </div>
      <div>
        <dt>Entrée ouverte</dt>
        <dd>
          de {heure(ouvre)} à {heure(ferme)}
        </dd>
      </div>
      <div>
        <dt>Rappel dans tes échanges avec le staff</dt>
        <dd>1 h avant</dd>
      </div>
    </dl>
  );
}
