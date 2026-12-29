import type { ReactNode } from "react";
import { ChevronRight, TriangleAlert, type LucideIcon } from "lucide-react";
import type { ModEntry, OptionalMod } from "../../lib/launcher";
import { cn } from "../../lib/cn";
import { poids } from "../../lib/moment";
import { Bascule } from "../affiches";
import { ficheMod } from "./noms";

// Les cartes de Mods et Shaders : un pavé et son pictogramme à gauche, le nom, une ligne.
// Pavé crème pour nos mods, laque sombre pour les autres.

/** « 0.7.3 » pour « 0.7.3+mc26.3 » : la fin ne dit que la version de Minecraft. */
const versionCourte = (v: string) => v.split("+")[0] || v;

export const estReborn = (fichier: string) => fichier.toLowerCase().startsWith("reborn-");

const pourquoi = (mod: ModEntry) =>
  mod.minecraftConstraint ? `Prévu pour Minecraft ${mod.minecraftConstraint}.` : "Pas fait pour cette version de Minecraft.";

/** Un mod du dossier ; il est imposé par le serveur, sauf ceux de l'équipe (`reserve`). */
export function CarteMod({ mod, reserve }: { mod: ModEntry; reserve: boolean }) {
  const { nom, icone: Icone, mot } = ficheMod(mod.fileName, mod.modId);
  const casse = mod.incompatibleWithTarget;
  return (
    <li
      className={cn("out-mod", casse && "out-mod--casse", estReborn(mod.fileName) && "out-mod--reborn")}
      title={[mod.fileName, mod.modVersion].filter(Boolean).join(", ")}
    >
      <span className="out-mod-pave" aria-hidden>
        {casse ? <TriangleAlert /> : <Icone />}
      </span>
      <div className="out-mod-tete">
        <h3>{nom}</h3>
        {mod.modVersion && <small>{versionCourte(mod.modVersion)}</small>}
        <span className="out-mod-etiquette">{casse ? "Incompatible" : reserve ? "Équipe" : "Obligatoire"}</span>
      </div>
      <p className="out-mod-ligne">
        <span>{casse ? pourquoi(mod) : (mot ?? (mod.modId && mod.fileName))}</span>
        <small>{poids(mod.sizeBytes)}</small>
      </p>
    </li>
  );
}

type PropsChoix = {
  mod: OptionalMod;
  /** Le fichier du dossier, s'il ne va pas avec cette version de Minecraft. */
  casse?: ModEntry;
  onBasculer: (active: boolean) => void;
};

/** Un mod au choix et sa bascule, appliquée au prochain « Jouer ». */
export function CarteChoix({ mod, casse, onBasculer }: PropsChoix) {
  const { nom, icone: Icone, mot, lourd } = ficheMod(mod.filename);
  const attend = mod.enabled !== mod.installed;
  return (
    <li
      className={cn("out-mod out-mod--choix", mod.enabled && "out-mod--actif", casse && "out-mod--casse")}
      title={mod.filename}
    >
      <span className="out-mod-pave" aria-hidden>
        {casse ? <TriangleAlert /> : <Icone />}
      </span>
      <div className="out-mod-tete">
        <h3>{nom}</h3>
        <Bascule etiquette={nom} active={mod.enabled} onChange={onBasculer} />
      </div>
      <p className="out-mod-ligne">
        <span>
          {mot} {lourd && <b>{lourd}</b>}
        </span>
      </p>
      <small className="out-mod-etat">
        {casse
          ? `Incompatible. ${pourquoi(casse)}`
          : attend
            ? `${mod.enabled ? "Installé" : "Retiré"} au prochain lancement`
            : poids(mod.sizeBytes)}
      </small>
    </li>
  );
}

/** Résultat de recherche qui mène à une autre catégorie. */
export function CarteCategorie({ icone: Icone, nom, children, onClick }: { icone: LucideIcon; nom: string; children: ReactNode; onClick: () => void }) {
  return (
    <li>
      <button type="button" className="out-mod out-mod--lien" onClick={onClick}>
        <span className="out-mod-pave" aria-hidden>
          <Icone />
        </span>
        <span className="out-mod-tete">
          <b>{nom}</b>
          <ChevronRight aria-hidden />
        </span>
        <span className="out-mod-ligne">{children}</span>
      </button>
    </li>
  );
}
