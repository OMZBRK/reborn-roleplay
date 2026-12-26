'use client';

import { useState } from 'react';
import { BoutonIcone } from '@/components/ui/Button';
import { Input } from '@/components/ui/Field';
import styles from './creatures.module.css';

/**
 * Nombre avec « moins » et « plus », aussi facile au doigt qu'au clavier. Ne
 * rend jamais une valeur hors bornes : ce que l'on tape s'y range en sortant
 * du champ.
 */
export function Pas({
  id,
  label,
  valeur,
  min,
  max,
  pas = 1,
  decimales = false,
  unite,
  disabled = false,
  onChange,
}: {
  id?: string;
  /** Nom lu par les lecteurs d'écran, sur les trois contrôles. */
  label: string;
  valeur: number;
  min: number;
  max: number;
  /** Saut des boutons ; au clavier, toute valeur permise passe. */
  pas?: number;
  decimales?: boolean;
  unite?: string;
  disabled?: boolean;
  onChange: (v: number) => void;
}) {
  /** Texte en cours de frappe ; null : la valeur fait foi. */
  const [texte, setTexte] = useState<string | null>(null);
  const borner = (v: number) => Math.min(max, Math.max(min, decimales ? Math.round(v * 100) / 100 : Math.round(v)));

  function finir() {
    const v = Number((texte ?? '').replace(',', '.'));
    if (texte?.trim() && Number.isFinite(v) && borner(v) !== valeur) onChange(borner(v));
    setTexte(null);
  }
  // Les boutons tombent sur des multiples : 7, puis 10, puis 15.
  const suivant = (sens: 1 | -1) =>
    borner(decimales ? valeur + sens * pas : (sens > 0 ? Math.floor(valeur / pas) + 1 : Math.ceil(valeur / pas) - 1) * pas);

  return (
    <div className={styles.pas}>
      <BoutonIcone
        icone="minus"
        variante="secondary"
        label={`${label} : moins`}
        disabled={disabled || valeur <= min}
        onClick={() => onChange(suivant(-1))}
      />
      <Input
        id={id}
        aria-label={id ? undefined : label}
        inputMode={decimales ? 'decimal' : 'numeric'}
        autoComplete="off"
        disabled={disabled}
        value={texte ?? String(valeur).replace('.', ',')}
        onFocus={(e) => e.target.select()}
        onChange={(e) => setTexte(e.target.value)}
        onBlur={finir}
        onKeyDown={(e) => {
          if (e.key === 'Enter') finir();
          if (e.key !== 'ArrowUp' && e.key !== 'ArrowDown') return;
          e.preventDefault();
          setTexte(null);
          onChange(suivant(e.key === 'ArrowUp' ? 1 : -1));
        }}
      />
      <BoutonIcone
        icone="plus"
        variante="secondary"
        label={`${label} : plus`}
        disabled={disabled || valeur >= max}
        onClick={() => onChange(suivant(1))}
      />
      {unite && <span className={styles.unite}>{unite}</span>}
    </div>
  );
}
