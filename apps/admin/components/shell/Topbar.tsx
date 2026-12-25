'use client';

import { usePathname } from 'next/navigation';
import { useEtatServeur } from '@/lib/a-traiter';
import { useDroits } from '@/lib/droits';
import { nombre } from '@/lib/format';
import { pageCourante } from '@/lib/navigation';
import { MCAvatar } from '@/components/MCAvatar';
import { demanderSortie, useNaviguer } from '@/components/contenu/garde-sortie';
import { BoutonIcone } from '@/components/ui/Button';
import { GradeBadge } from '@/components/ui/GradeBadge';
import { Icone } from '@/components/ui/Icone';
import { Kbd } from '@/components/ui/Kbd';
import { Menu } from '@/components/ui/Menu';

/**
 * Barre du haut, à toutes les tailles (PANEL_V3 §2) : la recherche (Ctrl K),
 * l'état du serveur de jeu et le menu du compte. Sur téléphone, elle porte le
 * nom de la page, et la recherche et le menu passent dans la barre du bas.
 */
export function Topbar({
  onMenu,
  onRechercher,
  onAide,
  onDeconnecter,
}: {
  /** Replie la barre de gauche, ou ouvre le tiroir sous 1 024 px. */
  onMenu: () => void;
  onRechercher: () => void;
  onAide: () => void;
  onDeconnecter: () => void;
}) {
  const ici = pageCourante(usePathname() ?? '');
  return (
    <div className="topbar">
      <BoutonIcone icone="panel-left" label="Afficher ou replier le menu" onClick={onMenu} taille={18} className="max-md:hidden" />
      <b className="topbar-page md:hidden">{ici?.page.label ?? 'Réglages'}</b>
      <button type="button" className="topbar-recherche max-md:hidden" onClick={onRechercher}>
        <Icone nom="search" taille={16} />
        Rechercher
        <Kbd>Ctrl K</Kbd>
      </button>
      <EtatServeur />
      <Compte onAide={onAide} onDeconnecter={onDeconnecter} />
    </div>
  );
}

function EtatServeur() {
  const { data: etat, isError } = useEtatServeur();
  if (!etat && !isError) return null;
  const enLigne = !!etat?.online;
  return (
    <span
      className="topbar-serveur"
      title={
        enLigne
          ? `Serveur de jeu Reborn : ${nombre(etat!.players.online)} joueurs sur ${nombre(etat!.players.max)}`
          : 'Serveur de jeu Reborn hors ligne'
      }
    >
      <span className="badge-dot" data-ton={enLigne ? 'succes' : 'danger'} aria-hidden />
      {enLigne ? (
        <span>
          {nombre(etat!.players.online)}
          <span className="max-md:sr-only"> en ligne</span>
        </span>
      ) : (
        <span>
          <span className="max-md:sr-only">Serveur </span>hors ligne
        </span>
      )}
    </span>
  );
}

function Compte({ onAide, onDeconnecter }: { onAide: () => void; onDeconnecter: () => void }) {
  const naviguer = useNaviguer();
  const { moi } = useDroits();
  if (!moi) return <span className="face mx-2" style={{ width: 28, height: 28 }} />;
  const nom = moi.displayName ?? moi.minecraftUsername;
  return (
    <Menu
      label="Mon compte"
      className="topbar-compte"
      entete={
        <div className="flex items-center gap-3">
          <MCAvatar uuid={moi.minecraftUuid} size={36} />
          <div className="min-w-0">
            <div className="truncate font-semibold text-fg">{nom}</div>
            <div className="mt-1">
              <GradeBadge role={moi.role} />
            </div>
          </div>
        </div>
      }
      entrees={[
        { cle: 'reglages', label: 'Réglages', icone: 'settings', onClick: () => void naviguer('/settings') },
        { cle: 'raccourcis', label: 'Raccourcis clavier', icone: 'keyboard', raccourci: '?', clavier: true, onClick: onAide },
        {
          cle: 'sortir',
          label: 'Se déconnecter',
          icone: 'log-out',
          onClick: async () => {
            if (await demanderSortie()) onDeconnecter();
          },
        },
      ]}
    >
      <MCAvatar uuid={moi.minecraftUuid} size={28} />
      <span className="max-w-[140px] truncate max-lg:hidden">{nom}</span>
      <Icone nom="chevron-down" taille={14} className="max-md:hidden" />
    </Menu>
  );
}
