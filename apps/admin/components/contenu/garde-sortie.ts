'use client';

import { useRouter } from 'next/navigation';
import { useCallback, useEffect, useRef } from 'react';
import { useConfirm } from '@/components/ui/Dialog';

/** L'étape de l'historique ajoutée par la garde est-elle celle affichée ? */
export const gardeArmee = () => (history.state as { garde?: boolean } | null)?.garde === true;

/** Travaux non enregistrés de la page ouverte. */
const gardes = new Set<() => Promise<boolean>>();

/** À attendre avant toute sortie décidée par le code : un travail en cours pose sa question. */
export async function demanderSortie(): Promise<boolean> {
  for (const quitter of [...gardes]) if (!(await quitter())) return false;
  return true;
}

/** Change de page depuis le code (palette, raccourcis, menu du compte) en passant par les gardes. */
export function useNaviguer(): (href: string) => Promise<void> {
  const router = useRouter();
  return useCallback(
    async (href) => {
      if (await demanderSortie()) router[gardeArmee() ? 'replace' : 'push'](href);
    },
    [router],
  );
}

/**
 * Travail non enregistré (fichier, technique, article, annonce). Rend
 * `quitter()`, à attendre avant de fermer l'éditeur ; un lien du panel,
 * `useNaviguer`, « Précédent » et la fermeture de l'onglet passent par la même
 * question. Après un enregistrement qui change d'adresse, change-la AVANT de
 * rendre `sale` à faux : la nouvelle adresse prend la place de l'étape de la
 * garde, alors que `history.back()` arriverait après elle et l'effacerait.
 */
export function useGardeSortie(sale: boolean, onAbandon?: () => void): () => Promise<boolean> {
  const { confirmer } = useConfirm();
  const router = useRouter();
  const ref = useRef({ sale, onAbandon });
  ref.current = { sale, onAbandon };
  /** Le staff a choisi de quitter : l'historique suit sa navigation. */
  const parti = useRef(false);

  const quitter = useCallback(async () => {
    if (!ref.current.sale) return true;
    const oui = await confirmer({
      titre: 'Quitter sans enregistrer ?',
      message: 'Tes modifications seront perdues.',
      confirmer: 'Quitter',
      annuler: 'Rester',
      danger: true,
    });
    if (oui) {
      parti.current = true;
      ref.current.onAbandon?.();
    }
    return oui;
  }, [confirmer]);

  useEffect(() => {
    if (!sale) return;
    const fermer = (e: BeforeUnloadEvent) => e.preventDefault();

    async function clic(e: MouseEvent) {
      const a = (e.target as Element).closest?.<HTMLAnchorElement>('a[href]');
      if (!a || a.target || a.download || e.button !== 0 || e.ctrlKey || e.metaKey || e.shiftKey)
        return;
      const url = new URL(a.href);
      // Une ancre de la page (« Aller au contenu ») ne quitte rien.
      if (url.origin !== location.origin || a.getAttribute('href')!.startsWith('#')) return;
      e.preventDefault();
      e.stopPropagation();
      if (await quitter()) router.replace(url.pathname + url.search);
    }

    // « Précédent » ne s'annule pas : une étape de plus dans l'historique, à la
    // même adresse, l'absorbe le temps de poser la question.
    const armer = () => history.pushState({ garde: true }, '', location.href);
    async function precedent() {
      if (gardeArmee()) return;
      if (await quitter()) {
        window.removeEventListener('popstate', precedent);
        history.back();
      } else armer();
    }

    parti.current = false;
    armer();
    gardes.add(quitter);
    window.addEventListener('beforeunload', fermer);
    window.addEventListener('popstate', precedent);
    document.addEventListener('click', clic, true);
    return () => {
      gardes.delete(quitter);
      window.removeEventListener('beforeunload', fermer);
      window.removeEventListener('popstate', precedent);
      document.removeEventListener('click', clic, true);
      // Enregistré sur place : l'étape en plus s'en va.
      if (gardeArmee() && !parti.current) history.back();
    };
  }, [sale, quitter, router]);

  return quitter;
}
