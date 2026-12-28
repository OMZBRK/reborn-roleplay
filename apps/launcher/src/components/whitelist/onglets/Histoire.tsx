// Étape 4 « Histoire » (partie RP), §2.3 et Q10.
//
// Mise en forme Markdown légère (G, I, S, Titre, Liste, Citation), qui insère la syntaxe
// autour de la sélection, et un aperçu tel que le staff le lira. Bornes de l'API (150 à
// 12 000 caractères) ; la zone grandit avec le texte, rien n'est jamais coupé. Puis les
// objectifs et le support visuel.

import { useEffect, useRef, useState, type KeyboardEvent } from "react";
import { TOUCHE } from "../../../lib/plateforme";
import { Champ, ZoneTexte } from "../../affiches";
import { useFormulaire } from "../contexte";
import { longueur, markdownSur, messageSupport, messageTexte } from "../regles";
import { ChampTexte, Compteur, Groupe, MarkdownSansLien } from "../ui";

type Outil = {
  id: string;
  libelle: string;
  titre: string;
  /** Lettre du raccourci annoncé par `titre` (avec Ctrl, ou Cmd sur Mac). */
  touche?: string;
  avant: string;
  apres?: string;
  ligne?: boolean;
};

const OUTILS: Outil[] = [
  { id: "g", libelle: "G", titre: `Gras (${TOUCHE}+B)`, touche: "b", avant: "**", apres: "**" },
  { id: "i", libelle: "I", titre: `Italique (${TOUCHE}+I)`, touche: "i", avant: "*", apres: "*" },
  { id: "s", libelle: "S", titre: "Barré", avant: "~~", apres: "~~" },
  { id: "titre", libelle: "Titre", titre: "Titre de partie", avant: "## ", ligne: true },
  { id: "liste", libelle: "Liste", titre: "Liste à puces", avant: "- ", ligne: true },
  { id: "citation", libelle: "Citation", titre: "Citation", avant: "> ", ligne: true },
];

export function OngletHistoire() {
  const { f, maj, options, montrerErreurs, erreursApi } = useFormulaire();
  const b = options.bornes;
  const zone = useRef<HTMLTextAreaElement>(null);
  const [apercu, setApercu] = useState(false);
  // L'aperçu remplace le champ, donc la barre d'outils avec lui : le clavier reste sur son bouton.
  const bascule = useRef<HTMLButtonElement>(null);
  const suivre = useRef(false);
  useEffect(() => {
    if (suivre.current) bascule.current?.focus({ preventScroll: true });
    suivre.current = false;
  }, [apercu]);
  const [quitte, setQuitte] = useState(false);
  const [supportQuitte, setSupportQuitte] = useState(false);

  const message = messageTexte(f.history, b.history);
  const trop = longueur(f.history) > b.history.max;
  const visible = message !== null && (quitte || montrerErreurs || trop);
  const erreurHistoire = erreursApi.history ?? (visible ? message : null);
  const erreurSupport = messageSupport(f.support, b.support);
  const supportVisible = erreurSupport !== null && (supportQuitte || montrerErreurs);

  function appliquer(o: Outil) {
    const el = zone.current;
    if (!el) return;
    const { selectionStart: a, selectionEnd: z, value } = el;
    let suivant: string;
    let curseur: [number, number];
    if (o.ligne) {
      const debut = value.lastIndexOf("\n", a - 1) + 1;
      suivant = value.slice(0, debut) + o.avant + value.slice(debut);
      curseur = [a + o.avant.length, z + o.avant.length];
    } else {
      const sel = value.slice(a, z) || "texte";
      suivant = value.slice(0, a) + o.avant + sel + (o.apres ?? "") + value.slice(z);
      curseur = [a + o.avant.length, a + o.avant.length + sel.length];
    }
    maj("history", suivant);
    requestAnimationFrame(() => {
      el.focus();
      el.setSelectionRange(curseur[0], curseur[1]);
    });
  }

  function raccourci(e: KeyboardEvent) {
    if (!(e.ctrlKey || e.metaKey) || e.altKey || e.shiftKey) return;
    const outil = OUTILS.find((o) => o.touche === e.key.toLowerCase());
    if (!outil) return;
    e.preventDefault();
    appliquer(outil);
  }

  const barre = (
    <span className="cnd-outils" role="toolbar" aria-label="Mise en forme">
      {!apercu &&
        OUTILS.map((o) => (
          <button
            key={o.id}
            type="button"
            data-outil={o.id}
            title={o.titre}
            aria-label={o.titre}
            onMouseDown={(e) => e.preventDefault()}
            onClick={() => appliquer(o)}
          >
            {o.libelle}
          </button>
        ))}
      <button
        ref={bascule}
        type="button"
        className="af-lien"
        onClick={() => {
          suivre.current = true;
          setApercu((v) => !v);
        }}
      >
        {apercu ? "Écrire" : "Aperçu"}
      </button>
    </span>
  );

  return (
    <>
      {apercu ? (
        <Groupe label="L’histoire de ton personnage" droite={barre} ancre="history" aide={<Compteur valeur={f.history} bornes={b.history} avecMots />} erreur={erreurHistoire}>
          <div className="cnd-apercu af-defile">
            {f.history.trim() ? (
              // Un lien deviné par le Markdown (adresse nue) n'ouvre rien ici.
              <MarkdownSansLien content={markdownSur(f.history)} />
            ) : (
              "Rien à afficher pour l’instant."
            )}
          </div>
        </Groupe>
      ) : (
        <div data-champ="history">
          <ZoneTexte
            label="L’histoire de ton personnage"
            droite={barre}
            zoneRef={zone}
            valeur={f.history}
            onChange={(v) => maj("history", v)}
            onBlur={() => setQuitte(true)}
            onKeyDown={raccourci}
            lignes={7}
            placeholder="D’où il vient, qui l’a formé, ce qu’il cherche."
            aide={<Compteur valeur={f.history} bornes={b.history} avecMots />}
            erreur={erreurHistoire}
          />
        </div>
      )}

      <ChampTexte
        label="Ses objectifs"
        ancre="objectives"
        valeur={f.objectives}
        onChange={(v) => maj("objectives", v)}
        bornes={b.objectives}
        message={messageTexte(f.objectives, b.objectives)}
        forcer={montrerErreurs}
        erreurApi={erreursApi.objectives}
        placeholder="Ce qu’il veut devenir et ce que tu veux lui faire vivre, à court, moyen et long terme."
        lignes={4}
      />

      <div data-champ="support">
        <Champ
          label="Un support visuel"
          droite="facultatif"
          aide="Un lien YouTube, Canva ou une image qui montre ton personnage."
          erreur={erreursApi.support ?? (supportVisible ? erreurSupport : null)}
          placeholder="https://"
          valeur={f.support}
          onChange={(v) => maj("support", v)}
          onBlur={() => setSupportQuitte(true)}
          autoComplete="off"
          spellCheck={false}
        />
      </div>
    </>
  );
}
