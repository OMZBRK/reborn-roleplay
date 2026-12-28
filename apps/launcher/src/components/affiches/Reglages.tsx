import { createContext, useContext, useId, type ReactNode } from "react";
import { cn } from "../../lib/cn";

// Une ligne de réglage donne son nom et son explication à la commande qu'elle contient :
// Bascule, Curseur et Choix se nomment tout seuls, sans répéter le texte.
type NomsRang = { nom?: string; mot?: string };
const Noms = createContext<NomsRang>({});

function useNoms(etiquette?: string) {
  const { nom, mot } = useContext(Noms);
  return etiquette ? { "aria-label": etiquette } : { "aria-labelledby": nom, "aria-describedby": mot };
}

type PropsRang = {
  nom: ReactNode;
  /** Une phrase au plus. */
  explication?: ReactNode;
  /** La commande, à droite. */
  children?: ReactNode;
  /** Sous la ligne, sur toute la largeur : un état, une erreur. */
  suite?: ReactNode;
  className?: string;
};

/** Une ligne de réglage : nom, explication, commande. */
export function Rang({ nom, explication, children, suite, className }: PropsRang) {
  const id = useId();
  return (
    <div className={cn("af-rang", className)}>
      <span id={`${id}n`} className="af-rang-nom">
        {nom}
      </span>
      <span id={`${id}m`} className="af-rang-mot">
        {explication}
      </span>
      <div className="af-rang-bout">
        <Noms.Provider value={{ nom: `${id}n`, mot: explication ? `${id}m` : undefined }}>{children}</Noms.Provider>
      </div>
      {suite && <div className="af-rang-suite">{suite}</div>}
    </div>
  );
}

type PropsBascule = {
  active: boolean;
  onChange: (active: boolean) => void;
  /** Nom lu, si la bascule n'est pas dans un <Rang>. */
  etiquette?: string;
  disabled?: boolean;
};

/** Interrupteur oui ou non. */
export function Bascule({ active, onChange, etiquette, disabled }: PropsBascule) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={active}
      {...useNoms(etiquette)}
      disabled={disabled}
      className="af-bascule"
      onClick={() => onChange(!active)}
    />
  );
}

type PropsCurseur = {
  valeur: number;
  min: number;
  max: number;
  pas?: number;
  onChange: (valeur: number) => void;
  /** Une fois le curseur lâché : pour enregistrer sans le faire à chaque pas. */
  onFin?: () => void;
  /** Ce qui s'affiche à droite, et ce que lit le lecteur d'écran (« 4 Go »). */
  affiche?: (valeur: number) => string;
  etiquette?: string;
  disabled?: boolean;
};

/** Curseur avec sa valeur à droite. */
export function Curseur({ valeur, min, max, pas = 1, onChange, onFin, affiche = String, etiquette, disabled }: PropsCurseur) {
  const plein = max > min ? ((valeur - min) / (max - min)) * 100 : 0;
  return (
    <span className="af-curseur">
      <input
        type="range"
        value={valeur}
        min={min}
        max={max}
        step={pas}
        disabled={disabled}
        aria-valuetext={affiche(valeur)}
        {...useNoms(etiquette)}
        style={{ ["--plein" as string]: `${plein}%` }}
        onChange={(e) => onChange(Number(e.target.value))}
        onPointerUp={onFin}
        onKeyUp={onFin}
        onBlur={onFin}
      />
      <output>{affiche(valeur)}</output>
    </span>
  );
}

type PropsChoix<T extends string> = {
  valeur: T;
  options: readonly { valeur: T; label: string }[];
  onChange: (valeur: T) => void;
  etiquette?: string;
  disabled?: boolean;
  id?: string;
};

/** Liste déroulante. */
export function Choix<T extends string>({ valeur, options, onChange, etiquette, disabled, id }: PropsChoix<T>) {
  return (
    <select id={id} className="af-choix" value={valeur} disabled={disabled} {...useNoms(etiquette)} onChange={(e) => onChange(e.target.value as T)}>
      {options.map((o) => (
        <option key={o.valeur} value={o.valeur}>
          {o.label}
        </option>
      ))}
    </select>
  );
}
