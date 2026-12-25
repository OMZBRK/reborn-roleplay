'use client';

import Link from 'next/link';
import { usePathname } from 'next/navigation';
import { useCompteursMenu } from '@/lib/a-traiter';
import { useDroits } from '@/lib/droits';
import { groupesPermis, pageCourante } from '@/lib/navigation';
import { Icone, type NomIcone } from '@/components/ui/Icone';
import logo from './logo.png';

/**
 * Barre de gauche (PANEL_V3 §2) : toutes les pages du grade, sous des titres
 * simples. 248 px, repliable en icônes (le nom s'affiche alors au survol et
 * au focus) ; tiroir sous 1 024 px. Compteurs
 * rafraîchis toutes les 30 s, en rouge seulement au-delà du seuil de retard.
 */
export function Sidebar({ ouvert, onNaviguer }: { ouvert: boolean; onNaviguer: () => void }) {
  const chemin = usePathname() ?? '';
  const { capacites } = useDroits();
  const compteurs = useCompteursMenu();
  const courante = pageCourante(chemin)?.page.cle;

  return (
    <aside className="side" data-ouvert={ouvert} aria-label="Navigation du panel">
      <Link href="/dashboard" className="side-brand" onClick={onNaviguer} aria-label="Reborn, accueil du panel staff">
        {/* eslint-disable-next-line @next/next/no-img-element */}
        <img src={logo.src} alt="" width={26} height={28} />
        <span>
          Reborn <small>Staff</small>
        </span>
      </Link>

      <nav className="side-nav" aria-label="Pages">
        {groupesPermis(capacites).map((g) => (
          <div key={g.cle} className="side-groupe" role="group" aria-label={g.label ?? undefined}>
            {g.label && <div className="side-titre">{g.label}</div>}
            {g.pages.map((p) => (
              <Lien
                key={p.cle}
                href={p.href}
                label={p.label}
                icone={p.icone}
                actif={p.cle === courante}
                compteur={compteurs[p.cle]}
                onNaviguer={onNaviguer}
              />
            ))}
          </div>
        ))}
      </nav>

      <nav className="side-foot" aria-label="Réglages">
        <Lien
          href="/settings"
          label="Réglages"
          icone="settings"
          actif={chemin === '/settings'}
          onNaviguer={onNaviguer}
        />
      </nav>
    </aside>
  );
}

function Lien({
  href,
  label,
  icone,
  actif,
  compteur,
  onNaviguer,
}: {
  href: string;
  label: string;
  icone: NomIcone;
  actif: boolean;
  compteur?: { n: number; retard: boolean };
  onNaviguer: () => void;
}) {
  const n = compteur?.n ?? 0;
  const retard = !!compteur?.retard;
  return (
    <Link
      href={href}
      onClick={onNaviguer}
      className="side-link"
      aria-current={actif ? 'page' : undefined}
      aria-label={n > 0 ? `${label}, ${n} en attente${retard ? ', dont en retard' : ''}` : label}
    >
      <Icone nom={icone} />
      <span className="side-label">{label}</span>
      {n > 0 && (
        <span className={`compteur ${retard ? 'late' : ''}`} aria-hidden>
          {n > 99 ? '99+' : n}
        </span>
      )}
    </Link>
  );
}
