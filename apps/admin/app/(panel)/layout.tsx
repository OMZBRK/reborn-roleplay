'use client';

import { useQueryClient } from '@tanstack/react-query';
import { usePathname, useRouter } from 'next/navigation';
import { Suspense, useEffect, useRef, useState } from 'react';
import { BarreBas } from '@/components/shell/BarreBas';
import { CommandPalette } from '@/components/shell/CommandPalette';
import { useMenuReplie } from '@/components/shell/menu-replie';
import { AideRaccourcis, RaccourcisGlobaux } from '@/components/shell/Raccourcis';
import { Sidebar } from '@/components/shell/Sidebar';
import { Topbar } from '@/components/shell/Topbar';
import { Button } from '@/components/ui/Button';
import { Chargement, EmptyState, ErrorState } from '@/components/ui/States';
import { fermerSession } from '@/lib/api';
import { isAuthenticated } from '@/lib/auth';
import { oublierBrouillons } from '@/lib/brouillons';
import { useDroits } from '@/lib/droits';

/**
 * Coquille du panel v3 (PANEL_V3 §2) : barre de gauche avec toutes les pages
 * du grade, barre du haut, palette Ctrl K, raccourcis globaux. Sous 1 024 px
 * la barre de gauche devient un tiroir ; sur téléphone, une barre du bas
 * garde l'essentiel sous le pouce.
 */
export default function PanelLayout({ children }: { children: React.ReactNode }) {
  const router = useRouter();
  const chemin = usePathname();
  const qc = useQueryClient();
  const [pret, setPret] = useState(false);
  const [tiroir, setTiroir] = useState(false);
  const [palette, setPalette] = useState(false);
  const [aide, setAide] = useState(false);
  const [replie, basculerReplie] = useMenuReplie();

  useEffect(() => {
    if (!isAuthenticated()) {
      router.replace('/');
      return;
    }
    setPret(true);
  }, [router]);

  // Le tiroir se referme à chaque changement de page, et avec Échap. Ouvert,
  // il prend le focus (le reste de la page est `inert`) et le rend en partant.
  useEffect(() => setTiroir(false), [chemin]);
  useEffect(() => {
    if (!tiroir) return;
    const avant = document.activeElement as HTMLElement | null;
    document.querySelector<HTMLElement>('.side-link')?.focus();
    const touche = (e: KeyboardEvent) => e.key === 'Escape' && setTiroir(false);
    window.addEventListener('keydown', touche);
    return () => {
      window.removeEventListener('keydown', touche);
      avant?.focus();
    };
  }, [tiroir]);

  // Nouvelle page : le clavier et les lecteurs d'écran repartent de son contenu.
  const dernier = useRef(chemin);
  useEffect(() => {
    if (dernier.current === chemin) return;
    dernier.current = chemin;
    const contenu = document.getElementById('contenu');
    if (!contenu?.contains(document.activeElement)) contenu?.focus({ preventScroll: true });
  }, [chemin]);

  function deconnecter() {
    void fermerSession();
    oublierBrouillons();
    qc.clear();
    router.replace('/');
  }

  if (!pret) return null;

  return (
    <div className="app-shell" data-replie={replie || undefined}>
      <a href="#contenu" className="skip-link">
        Aller au contenu
      </a>
      <Sidebar ouvert={tiroir} onNaviguer={() => setTiroir(false)} />
      {tiroir && <div className="veil lg:hidden" onClick={() => setTiroir(false)} aria-hidden />}
      <div className="min-w-0" inert={tiroir}>
        <Topbar
          onMenu={() =>
            window.matchMedia('(min-width: 1024px)').matches ? basculerReplie() : setTiroir(true)
          }
          onRechercher={() => setPalette(true)}
          onAide={() => setAide(true)}
          onDeconnecter={deconnecter}
        />
        <main id="contenu" className="main" tabIndex={-1}>
          <GardeProfil onDeconnecter={deconnecter}>
            <Suspense fallback={null}>{children}</Suspense>
          </GardeProfil>
        </main>
      </div>
      <div inert={tiroir}>
        <BarreBas onRechercher={() => setPalette(true)} onMenu={() => setTiroir(true)} />
      </div>
      <CommandPalette ouvert={palette} onFermer={() => setPalette(false)} />
      <RaccourcisGlobaux onPalette={() => setPalette((v) => !v)} onAide={() => setAide(true)} />
      <AideRaccourcis ouvert={aide} onFermer={() => setAide(false)} />
    </div>
  );
}

/**
 * Le profil (et donc les capacités) doit être lu avant d'afficher une page :
 * sans lui, le panel ne sait pas ce qu'il peut montrer. Un compte sorti du
 * staff est arrêté ici.
 */
function GardeProfil({
  onDeconnecter,
  children,
}: {
  onDeconnecter: () => void;
  children: React.ReactNode;
}) {
  const { moi, charge, erreur, peut } = useDroits();
  if (charge) {
    return (
      <div className="page">
        <Chargement lignes={4} />
      </div>
    );
  }
  if (erreur && !moi) {
    return (
      <div className="page-narrow">
        <ErrorState erreur={erreur} onReessayer={() => window.location.reload()} />
      </div>
    );
  }
  if (!peut('panel.acceder')) {
    return (
      <div className="page-narrow">
        <EmptyState
          icone="lock"
          titre="Ton compte n’a pas accès au panel."
          aide="Si tu viens de rejoindre l’équipe, demande ton grade à un administrateur."
          action={<Button onClick={onDeconnecter}>Se déconnecter</Button>}
        />
      </div>
    );
  }
  return <>{children}</>;
}
