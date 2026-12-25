import type { ReactNode } from 'react';
import logo from '@/components/shell/logo.png';

/** Carte centrée, hors du panel : connexion, double authentification, page introuvable. */
export function CadreConnexion({
  titre,
  role,
  children,
}: {
  titre: ReactNode;
  /** Annonce aux lecteurs d'écran (`alert` pour un refus, `status` pour une attente). */
  role?: 'alert' | 'status';
  children?: ReactNode;
}) {
  return (
    <main className="flex min-h-dvh items-center justify-center px-4 py-8">
      <div className="card w-full max-w-[400px] p-8 text-center" role={role}>
        {/* eslint-disable-next-line @next/next/no-img-element */}
        <img src={logo.src} alt="" width={53} height={56} className="mx-auto" />
        <h1 className="mt-5 text-[22px] font-semibold leading-tight text-fg">{titre}</h1>
        {children}
      </div>
    </main>
  );
}
