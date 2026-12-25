import Link from 'next/link';
import type { ReactNode } from 'react';
import { Icone } from './Icone';

/**
 * En-tête de page (PANEL_V3 §4) : titre de 22 px, une ligne de sous-titre
 * facultative, actions à droite. `retour` sert aux fiches seulement : le lien
 * vers leur liste (« ‹ Tickets »). Une page de la barre de gauche n'en a pas :
 * la barre du haut dit déjà où l'on est, et sur téléphone elle porte le titre.
 */
export function PageHeader({
  titre,
  sousTitre,
  retour,
  actions,
  apresTitre,
}: {
  titre: ReactNode;
  sousTitre?: ReactNode;
  retour?: ReactNode;
  actions?: ReactNode;
  /** Pastille ou mention à côté du titre. */
  apresTitre?: ReactNode;
}) {
  return (
    <header className={`ph ${retour ? '' : 'ph-racine'}`}>
      <div className="min-w-0 flex-1">
        {retour}
        <div className="flex flex-wrap items-center gap-3">
          <h1 className="ph-title">{titre}</h1>
          {apresTitre}
        </div>
        {sousTitre && <div className="ph-sub">{sousTitre}</div>}
      </div>
      {actions && <div className="ph-act">{actions}</div>}
    </header>
  );
}

/** « ‹ Tickets » : retour d'une fiche vers sa liste. `onClick` quand la fiche n'a pas d'adresse (wiki). */
export function LienRetour({
  href,
  onClick,
  children,
}: {
  href?: string;
  onClick?: () => void;
  children: ReactNode;
}) {
  const contenu = (
    <>
      <Icone nom="chevron-left" taille={16} />
      {children}
    </>
  );
  return href ? (
    <Link href={href} className="retour">
      {contenu}
    </Link>
  ) : (
    <button type="button" className="retour" onClick={onClick}>
      {contenu}
    </button>
  );
}
