// Relecture d'un dossier, étape par étape et repliable : étape Envoi (avec « Modifier »)
// et « Mon dossier » une fois la candidature envoyée (lecture seule).

import { useEffect, useState, type ReactNode } from "react";
import { ChevronDown, Pause, Play } from "lucide-react";
import { Bouton } from "../affiches";
import type { CandidatureOptions } from "../../lib/candidature";
import { formatIpcError } from "../../lib/errors";
import { mmss } from "./format";
import {
  libelleDe,
  longueur,
  markdownSur,
  mots,
  nomComplet,
  nombre,
  ONGLETS,
  trancheAge,
  type Formulaire,
  type Manque,
  type OngletId,
} from "./regles";
import { MarkdownSansLien } from "./ui";
import { useLecture } from "./voix";

type Ligne = { cle: string; libelle: string; valeur: ReactNode; vide?: boolean };

/** Lecteur compact de la relecture : le Blob est là, ou chargé au premier clic. */
export function LecteurCompact({
  blob,
  charger,
  dureeSec,
  max,
}: {
  blob: Blob | null;
  charger?: () => Promise<Blob>;
  dureeSec: number | null;
  max: number;
}) {
  const [charge, setCharge] = useState<Blob | null>(null);
  const [chargement, setChargement] = useState(false);
  const [erreur, setErreur] = useState<string | null>(null);
  const [jouerApres, setJouerApres] = useState(false);
  const source = blob ?? charge;
  const lecture = useLecture(source);
  const { basculer } = lecture;

  // Chargé au premier clic : la lecture part dès que le fichier est là.
  useEffect(() => {
    if (!jouerApres || !source) return;
    setJouerApres(false);
    void basculer();
  }, [jouerApres, source, basculer]);

  async function cliquer() {
    if (source) {
      void lecture.basculer();
      return;
    }
    if (!charger) return;
    setChargement(true);
    setErreur(null);
    try {
      setCharge(await charger());
      setJouerApres(true);
    } catch (err) {
      setErreur(formatIpcError(err, "Réécoute impossible"));
    } finally {
      setChargement(false);
    }
  }

  return (
    <span className="cnd-ecoute">
      <Bouton variante="lien" icone={lecture.enLecture ? Pause : Play} occupe={chargement} onClick={() => void cliquer()}>
        {lecture.enLecture ? "Pause" : "Écouter"}
      </Bouton>
      <span className="cnd-temps">
        {mmss(lecture.position ?? dureeSec ?? 0)} <small>/ {mmss(max)}</small>
      </span>
      {(erreur || lecture.erreur) && <span className="af-champ-mot">{erreur ?? lecture.erreur}</span>}
    </span>
  );
}

export type DonneesRelecture = {
  f: Formulaire;
  options: CandidatureOptions;
  /** Rendu de la ligne « Enregistrement » (lecteur), ou null s'il n'y en a pas. */
  voix: ReactNode | null;
  /** Le micro a été testé (formulaire) ; non montré pour un dossier envoyé. */
  micTeste?: boolean;
  /** Champs de l'ancien formulaire, montrés seulement s'ils sont remplis (dossier migré). */
  ancien?: { motivation: string; experience: string; appearance: string };
};

function lignes(d: DonneesRelecture, onglet: OngletId): Ligne[] {
  const { f, options } = d;
  const l = options.listes;
  const t = (cle: string, libelle: string, v: string, markdown = false): Ligne => ({
    cle,
    libelle,
    valeur: v ? (
      <>
        {markdown ? <MarkdownSansLien content={markdownSur(v)} className="cnd-relu-texte af-defile" /> : <span className="cnd-relu-texte">{v}</span>}
        <small>
          {markdown && `${nombre(mots(v))} mots, `}
          {nombre(longueur(v))} caractères
        </small>
      </>
    ) : (
      "À remplir"
    ),
    vide: !v,
  });
  const v = (cle: string, libelle: string, val: string | null | undefined): Ligne => ({
    cle,
    libelle,
    valeur: val || "À remplir",
    vide: !val,
  });
  switch (onglet) {
    case "vous": {
      const out = [
        v("playerAge", "Âge", f.playerAge ? `${f.playerAge} ans` : null),
        v("rpYears", "Roleplay depuis", libelleDe(l.rpYears, f.rpYears)),
        v("narutoKnowledge", "Univers Naruto", libelleDe(l.narutoKnowledge, f.narutoKnowledge)),
        t("availability", "Disponibilités", f.availability),
        {
          cle: "discoverySource",
          libelle: "Découverte",
          valeur: libelleDe(l.discoverySource, f.discoverySource) ?? "Pas de réponse",
        },
      ];
      if (d.ancien?.experience) out.push(t("experience", "Expérience (ancien formulaire)", d.ancien.experience));
      if (d.ancien?.motivation) out.push(t("motivation", "Pourquoi Reborn ? (ancien formulaire)", d.ancien.motivation));
      return out;
    }
    case "personnage": {
      const tr = trancheAge(f.characterAge, f.characterType);
      const nom = nomComplet(f);
      const out = [
        v("firstName", "Prénom", f.firstName.trim() || null),
        v("lastName", "Nom de famille", f.lastName.trim() || null),
        { cle: "nomEnJeu", libelle: "Nom en jeu", valeur: nom || "À remplir", vide: !nom },
        v("characterType", "Type", libelleDe(l.characterType, f.characterType)),
        v("characterSex", "Sexe", libelleDe(l.characterSex, f.characterSex)),
        v("characterAge", "Âge", f.characterAge ? `${f.characterAge} ans${tr ? `, ${tr.toLowerCase()}` : ""}` : null),
      ];
      if (d.ancien?.appearance) out.push(t("appearance", "Caractère et apparence (ancien formulaire)", d.ancien.appearance));
      return out;
    }
    case "village": {
      const village = options.villages.find((x) => x.valeur === f.village);
      return [
        v("village", "Village", village ? village.valeur : f.village),
        { cle: "clan", libelle: "Clan", valeur: "Sans clan, on en rejoint un en jeu" },
      ];
    }
    case "histoire":
      return [
        t("history", "Histoire", f.history, true),
        t("objectives", "Objectifs roleplay", f.objectives),
        { cle: "support", libelle: "Support visuel", valeur: f.support.trim() || "Aucun (facultatif)" },
      ];
    case "voix": {
      const out: Ligne[] = [];
      if (d.micTeste !== undefined) {
        out.push(v("micTeste", "Micro", d.micTeste || d.voix ? "Testé, il fonctionne" : null));
      }
      out.push({
        cle: "voix",
        libelle: "Enregistrement",
        vide: d.voix === null,
        valeur: d.voix ?? "À enregistrer",
      });
      return out;
    }
    case "envoi":
      return [];
  }
}

export function BlocRelecture({
  onglet,
  donnees,
  ouvert,
  onBascule,
  manques,
  verrouille,
  onModifier,
}: {
  onglet: OngletId;
  donnees: DonneesRelecture;
  ouvert: boolean;
  onBascule: () => void;
  /** Manques de cet onglet (formulaire) ; absent pour un dossier envoyé. */
  manques?: Manque[];
  /** Partie validée, verrouillée (« À revoir » partiel). */
  verrouille?: boolean;
  onModifier?: () => void;
}) {
  const o = ONGLETS.find((x) => x.id === onglet);
  const n = manques?.length ?? 0;
  const manquants = new Set((manques ?? []).map((m) => m.champ));
  return (
    <section className="cnd-relu">
      <div className="cnd-relu-tete">
        <h2>
          <button type="button" aria-expanded={ouvert} onClick={onBascule}>
            {o?.libelle}
            <ChevronDown aria-hidden />
          </button>
        </h2>
        {manques !== undefined && (verrouille || n > 0) && (
          <span className="af-champ-mot">{verrouille ? "Validé par le staff" : `${n} à remplir`}</span>
        )}
        {onModifier && !verrouille && (
          <Bouton variante="lien" onClick={onModifier} aria-label={`Modifier : ${o?.libelle}`}>
            Modifier
          </Bouton>
        )}
      </div>
      {ouvert && (
        <dl>
          {lignes(donnees, onglet).map((l) => (
            <div key={l.cle}>
              <dt>{l.libelle}</dt>
              <dd data-vide={l.vide || undefined}>
                {l.vide && manques === undefined ? "Non renseigné" : l.valeur}
                {!l.vide && manquants.has(l.cle) && <small data-souci>À corriger</small>}
              </dd>
            </div>
          ))}
        </dl>
      )}
    </section>
  );
}
