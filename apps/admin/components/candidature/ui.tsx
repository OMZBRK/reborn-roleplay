'use client';

import { Mot } from '@/components/ui/Button';

/** Choix d'une décision (Accepter · À revoir · Refuser), comme au Poste de garde. */
export function ChoixDecision<T extends string>({
  options,
  valeur,
  onChange,
  label,
}: {
  options: Array<{ valeur: T; label: string; danger?: boolean }>;
  valeur: T | null;
  onChange: (v: T) => void;
  label: string;
}) {
  return (
    <div className="flex gap-2" role="group" aria-label={label}>
      {options.map((o) => (
        <Mot
          key={o.valeur}
          ton={o.danger ? 'danger' : 'or'}
          aria-pressed={valeur === o.valeur}
          onClick={() => onChange(o.valeur)}
          className="flex-1"
        >
          {o.label}
        </Mot>
      ))}
    </div>
  );
}
