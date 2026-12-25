import Link from 'next/link';
import type { ReactNode } from 'react';
import { Icone, type NomIcone } from './Icone';

/**
 * Tuile de chiffre (PANEL_V2 §8.3) : libellé portant sa fenêtre (« · 7 jours »),
 * chiffre, détail dessous. Avec `href`, toute la tuile est un lien. Sans
 * donnée collectée, la tuile dit d'où viendra le chiffre (`aBrancher`),
 * jamais un zéro inventé.
 */
export function StatTile({
  label,
  icone,
  valeur,
  unite,
  detail,
  aBrancher,
  href,
  chargement = false,
}: {
  label: ReactNode;
  icone?: NomIcone;
  valeur?: ReactNode;
  unite?: ReactNode;
  detail?: ReactNode;
  /** Explique pourquoi le chiffre n'est pas encore là. */
  aBrancher?: ReactNode;
  href?: string;
  chargement?: boolean;
}) {
  const vide = aBrancher !== undefined;
  const contenu = (
    <>
      <div className="tile-l">
        {icone && <Icone nom={icone} taille={16} />}
        {label}
      </div>
      {vide ? (
        <>
          <div className="tile-v">À brancher</div>
          <div className="tile-d">{aBrancher}</div>
        </>
      ) : (
        <>
          <div className="tile-v">
            {chargement ? <span className="sk my-2 w-16" /> : valeur}
            {unite && !chargement && <small>{unite}</small>}
          </div>
          <div className="tile-d">{!chargement && detail}</div>
        </>
      )}
    </>
  );
  const classes = `card tile ${vide ? 'vide' : ''}`;
  return href ? (
    <Link href={href} className={classes}>
      {contenu}
    </Link>
  ) : (
    <div className={classes}>{contenu}</div>
  );
}
