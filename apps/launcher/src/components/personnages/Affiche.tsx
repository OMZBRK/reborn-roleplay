// Un personnage en affiche : son nom, son histoire, ses quatre ou cinq lignes. Ni l'API ni
// le launcher ne connaissent son apparence : l'emblème de son clan, sinon de son village,
// est cousu sur une étoffe laquée, pendue devant la tour. Jamais un visage au hasard.

import { useLayoutEffect, useRef, useState } from "react";
import { cn } from "../../lib/cn";
import { couper } from "../../lib/texte";
import type { PersonnageCompte } from "../../lib/personnages";
import { useSettingsStore } from "../../stores/settings-store";
import { Bouton } from "../affiches";
import { Emblem } from "../whitelist/ui";
import { FichePersonnage, origine } from "./Fiche";
import { tempsDeJeu, texteBrut } from "./format";
import { emblemeClan, emblemeVillage, eteint, grade, nomComplet, villageCourt } from "./identite";
import { Numero } from "./Numero";

/** Le début du récit : trois lignes, deux si l'état du personnage s'affiche au-dessus. */
const RECIT_MAX = 125;
const RECIT_COURT_MAX = 80;

/** Le nom, à 114 px ; plus petit s'il ne tient pas dans la page, remesuré quand la barre
 *  latérale en change la largeur. */
function Nom({ children }: { children: string }) {
  const titre = useRef<HTMLHeadingElement>(null);
  const menuReduit = useSettingsStore((s) => s.ui.menuReduit);
  useLayoutEffect(() => {
    const el = titre.current;
    if (!el) return;
    let annule = false;
    const ajuster = () => {
      if (annule) return;
      el.style.fontSize = "";
      const part = el.clientWidth / el.scrollWidth;
      if (part < 1) el.style.fontSize = `${Math.floor(114 * part)}px`;
    };
    ajuster();
    // Aussi juste après : App.tsx ne pose la nouvelle largeur qu'une fois cet effet passé.
    void document.fonts.ready.then(ajuster);
    return () => {
      annule = true;
    };
  }, [children, menuReduit]);
  return (
    <h1 ref={titre} className="af-grand af-monte cnd-perso-nom" data-titre-page>
      {children}
    </h1>
  );
}

export function AffichePersonnage({ perso }: { perso: PersonnageCompte }) {
  const [fiche, setFiche] = useState(false);
  const recit = perso.dossier ? texteBrut(perso.dossier.history).replace(/\s+/g, " ") : "";
  const rang = grade(perso);
  const embleme = emblemeClan(perso.clan) ?? emblemeVillage(perso.village);
  return (
    <>
      <p aria-hidden className="af-lieu">
        Personnages
      </p>
      {embleme && (
        <div aria-hidden className={cn("cnd-etoffe", eteint(perso) && "cnd-etoffe--eteinte")}>
          <i />
          <div>
            <Emblem src={embleme} taille={196} />
          </div>
        </div>
      )}
      <Nom>{nomComplet(perso)}</Nom>
      <div className="cnd-perso-corps af-pose">
        {perso.state !== "ALIVE" && (
          <p className="cnd-perso-etat">{perso.state === "DEAD" ? "Mort RP, il ne se joue plus." : "Supprimé, il ne se joue plus."}</p>
        )}
        <p className="cnd-perso-recit" data-court={perso.state !== "ALIVE" || undefined}>
          {recit ? couper(recit, perso.state === "ALIVE" ? RECIT_MAX : RECIT_COURT_MAX) : origine(perso)}
        </p>
        <Bouton variante="lien" onClick={() => setFiche(true)}>
          {recit ? "Lire toute sa fiche" : "Voir toute sa fiche"}
        </Bouton>
        <dl className="cnd-fiche">
          <div>
            <dt>{rang ? "Grade" : "Type"}</dt>
            <dd>{rang ?? (perso.type === "CIVIL" ? "Civil" : "Ninja")}</dd>
          </div>
          <div>
            <dt>Clan</dt>
            <dd>{perso.clan ?? "Sans clan"}</dd>
          </div>
          {perso.village && (
            <div>
              <dt>Village</dt>
              <dd>{villageCourt(perso.village)}</dd>
            </div>
          )}
          <div>
            <dt>Temps de jeu</dt>
            <dd>{tempsDeJeu(perso.playMinutes)}</dd>
          </div>
          <div>
            <dt>N° de personnage</dt>
            <dd>
              <Numero numero={perso.playerNumber} />
            </dd>
          </div>
        </dl>
      </div>
      <FichePersonnage perso={perso} ouverte={fiche} onFermer={() => setFiche(false)} />
    </>
  );
}
