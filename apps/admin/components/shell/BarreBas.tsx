'use client';

import Link from 'next/link';
import { usePathname } from 'next/navigation';
import { useCompteursMenu } from '@/lib/a-traiter';
import { useDroits } from '@/lib/droits';
import { pageCourante, pagesPermises, type ClePage } from '@/lib/navigation';
import { Icone } from '@/components/ui/Icone';

/** Pages les plus utiles au pouce, par ordre de préférence : les deux premières permises sont affichées. */
const AU_POUCE: readonly ClePage[] = [
  'candidatures',
  'tickets',
  'console',
  'carte',
  'creatures',
  'joueurs',
  'fichiers',
  'transferts',
  'wiki',
  'idees',
];

/** Barre du bas, téléphone seulement : Accueil, deux pages du grade, Rechercher, Menu (le tiroir). */
export function BarreBas({ onRechercher, onMenu }: { onRechercher: () => void; onMenu: () => void }) {
  const courante = pageCourante(usePathname() ?? '')?.page.cle;
  const { capacites } = useDroits();
  const compteurs = useCompteursMenu();
  const permises = pagesPermises(capacites);
  const choisies = AU_POUCE.filter((c) => permises.some((p) => p.cle === c)).slice(0, 2);
  const pages = permises.filter((p) => p.cle === 'accueil' || choisies.includes(p.cle));

  return (
    <nav className="barre-bas" aria-label="Accès rapide">
      {pages.map((p) => {
        const { n = 0, retard = false } = compteurs[p.cle] ?? {};
        return (
          <Link
            key={p.cle}
            href={p.href}
            className="barre-bas-l"
            aria-current={p.cle === courante ? 'page' : undefined}
            aria-label={n > 0 ? `${p.label}, ${n} en attente` : p.label}
          >
            <span className="relative">
              <Icone nom={p.icone} taille={20} />
              {n > 0 && (
                <span className={`compteur ${retard ? 'late' : ''}`} aria-hidden>
                  {n > 99 ? '99+' : n}
                </span>
              )}
            </span>
            {p.label}
          </Link>
        );
      })}
      <button type="button" className="barre-bas-l" onClick={onRechercher}>
        <Icone nom="search" taille={20} />
        Rechercher
      </button>
      <button type="button" className="barre-bas-l" onClick={onMenu}>
        <Icone nom="menu" taille={20} />
        Menu
      </button>
    </nav>
  );
}
