'use client';

import { Select } from '@/components/ui/Field';
import { Segmented } from '@/components/ui/Tabs';

/**
 * Onglets d'une liste trop nombreux pour un téléphone : segments à l'écran,
 * liste déroulante sous 768 px, pour qu'aucun choix ne sorte du cadre.
 */
export function OngletsListe<T extends string>({
  options,
  valeur,
  onChange,
  label,
  classeEtroit = '',
}: {
  /** `etroit` : libellé dans la liste déroulante quand le mot court ne suffit pas. */
  options: Array<{ valeur: T; label: string; etroit?: string; n?: number | null }>;
  valeur: T;
  onChange: (v: T) => void;
  label: string;
  /** Largeur de la liste déroulante (deux filtres côte à côte au téléphone). */
  classeEtroit?: string;
}) {
  return (
    <>
      <Segmented<T>
        label={label}
        options={options}
        valeur={valeur}
        onChange={onChange}
        className="max-md:hidden"
      />
      <Select
        aria-label={label}
        value={valeur}
        onChange={(e) => onChange(e.target.value as T)}
        className={`md:hidden ${classeEtroit}`}
      >
        {options.map((o) => (
          <option key={o.valeur} value={o.valeur}>
            {o.etroit ?? o.label}
            {o.n != null && ` (${o.n})`}
          </option>
        ))}
      </Select>
    </>
  );
}
