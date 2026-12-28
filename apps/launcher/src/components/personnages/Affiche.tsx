// Un personnage en affiche : son nom, son histoire, ses quatre ou cinq lignes. Ni l'API ni
// le launcher ne connaissent son apparence : l'emblème de son clan, sinon de son village,
// tient la scène. Jamais un visage au hasard.

import { useLayoutEffect, useRef, useState } from "react";
import type { PersonnageCompte } from "../../lib/personnages";
import { Bouton } from "../affiches";
import { Emblem } from "../whitelist/ui";
import { FichePersonnage, origine } from "./Fiche";
import { tempsDeJeu, texteBrut } from "./format";
import { emblemeClan, emblemeVillage, eteint, grade, nomComplet, villageCourt } from "./identite";
import { Numero } from "./Numero";

/** Le nom, à 114 px ; plus petit s'il ne tient pas dans la page. */
function Nom({ children }: { children: string }) {
  const titre = useRef<HTMLHeadingElement>(null);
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
    void document.fonts.ready.then(ajuster);
    return () => {
      annule = true;
    };
  }, [children]);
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
  return (
    <>
      <p aria-hidden className="af-lieu">
        Personnages
      </p>
      <Emblem
        src={emblemeClan(perso.clan) ?? emblemeVillage(perso.village) ?? undefined}
        taille={330}
        className={eteint(perso) ? "cnd-perso-embleme cnd-perso-embleme--eteint" : "cnd-perso-embleme"}
      />
      <Nom>{nomComplet(perso)}</Nom>
      <div className="cnd-perso-corps af-pose">
        {perso.state !== "ALIVE" && (
          <p className="cnd-perso-etat">{perso.state === "DEAD" ? "Mort RP, il ne se joue plus." : "Supprimé, il ne se joue plus."}</p>
        )}
        <p className="cnd-perso-recit" data-court={perso.state !== "ALIVE" || undefined}>
          {recit || origine(perso)}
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
