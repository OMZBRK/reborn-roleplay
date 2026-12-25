'use client';

import { useEffect, useRef } from 'react';
import { useDroits } from '@/lib/droits';
import { pagesPermises } from '@/lib/navigation';
import { preferences } from '@/lib/preferences';
import { dansUnChamp } from '@/lib/raccourcis';
import { useNaviguer } from '@/components/contenu/garde-sortie';
import { Dialog, fenetreOuverte } from '@/components/ui/Dialog';
import { Kbd } from '@/components/ui/Kbd';

/**
 * Raccourcis valables partout (PANEL_V2 §11) : Ctrl K ouvre la palette,
 * « / » va au champ de recherche de la page, « G » puis une lettre change de
 * page, « ? » ouvre l'aide. Inactifs dans un champ (sauf Ctrl K), quand
 * une fenêtre est ouverte ou quand le staff les a coupés.
 */
export function RaccourcisGlobaux({
  onPalette,
  onAide,
}: {
  onPalette: () => void;
  onAide: () => void;
}) {
  const naviguer = useNaviguer();
  const { capacites } = useDroits();
  const attenteG = useRef<number | null>(null);
  const palette = useRef(onPalette);
  palette.current = onPalette;
  const aide = useRef(onAide);
  aide.current = onAide;
  const caps = useRef(capacites);
  caps.current = capacites;

  useEffect(() => {
    function surTouche(e: KeyboardEvent) {
      if (e.defaultPrevented || e.isComposing) return;
      // Ctrl K : même dans un champ, même raccourcis coupés (c'est la recherche).
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        palette.current();
        return;
      }
      if (!preferences().raccourcis || fenetreOuverte()) return;
      if (e.ctrlKey || e.metaKey || e.altKey || dansUnChamp(e.target)) return;

      if (attenteG.current !== null) {
        window.clearTimeout(attenteG.current);
        attenteG.current = null;
        const page = pagesPermises(caps.current).find((p) => p.touche === e.key.toLowerCase());
        if (page) {
          e.preventDefault();
          e.stopPropagation();
          void naviguer(page.href);
        }
        return;
      }
      if (e.key === 'g' || e.key === 'G') {
        attenteG.current = window.setTimeout(() => {
          attenteG.current = null;
        }, 1200);
        return;
      }
      if (e.key === '/') {
        const champ = document.querySelector<HTMLInputElement>(
          'main input[type="search"], main input[data-recherche]',
        );
        if (champ) {
          e.preventDefault();
          champ.focus();
        }
        return;
      }
      if (e.key === '?') {
        e.preventDefault();
        aide.current();
      }
    }
    // Phase de capture : la séquence « G puis lettre » passe avant les
    // raccourcis de la page (« P » prend une ligne, « G P » va à Statistiques).
    window.addEventListener('keydown', surTouche, true);
    return () => window.removeEventListener('keydown', surTouche, true);
  }, [naviguer]);

  return null;
}

const AIDE: Array<{ ou: string; lignes: Array<[string[], string]> }> = [
  {
    ou: 'Partout',
    lignes: [
      [['Ctrl', 'K'], 'Rechercher un joueur, un personnage, une page'],
      [['/'], 'Aller au champ de recherche de la page'],
      [['Échap'], 'Fermer la fenêtre ou le tiroir'],
      [['?'], 'Cette aide'],
    ],
  },
  {
    ou: 'Listes',
    lignes: [
      [['↓', '↑'], 'Ligne suivante, précédente'],
      [['Entrée'], 'Ouvrir'],
      [['P'], 'Prendre (Accueil)'],
    ],
  },
  {
    ou: 'Fiche candidature',
    lignes: [
      [['1 à 4'], 'HRP, Personnage, Histoire, Voix'],
      [['Espace'], 'Lire ou mettre en pause la voix'],
      [['V'], 'Valider (« Valider l’écrit » si HRP et RP attendent)'],
      [['R'], 'À revoir sur la partie en cours de lecture'],
      [['N', 'Maj N'], 'Dossier suivant, précédent'],
      [['P'], 'Prendre'],
      [['E'], 'Échanges'],
      [['O'], 'Note privée'],
    ],
  },
  {
    ou: 'Fiche ticket',
    lignes: [
      [['R'], 'Répondre'],
      [['P'], 'Prendre'],
      [['/'], 'Réponses types (en début de réponse)'],
      [['Ctrl', 'Entrée'], 'Envoyer'],
      [['Ctrl', 'Maj', 'Entrée'], 'Envoyer et résoudre'],
    ],
  },
];

export function AideRaccourcis({ ouvert, onFermer }: { ouvert: boolean; onFermer: () => void }) {
  const { capacites } = useDroits();
  return (
    <Dialog
      ouvert={ouvert}
      onFermer={onFermer}
      large
      titre="Raccourcis clavier"
      description="Inactifs dans un champ de saisie, sauf avec Ctrl. Refuser n’a jamais de touche seule. Désactivables dans Réglages › Préférences."
    >
      <div className="grid gap-5 sm:grid-cols-2">
        {[
          ...AIDE,
          {
            ou: 'Changer de page',
            lignes: pagesPermises(capacites).map((p): [string[], string] => [
              ['G', p.touche.toUpperCase()],
              p.label,
            ]),
          },
        ].map((bloc) => (
          <div key={bloc.ou} className="last:sm:col-span-2">
            <div className="eyebrow mb-2">{bloc.ou}</div>
            <ul className={bloc.ou === 'Changer de page' ? 'grid gap-2 sm:grid-cols-2 sm:gap-x-5' : 'grid gap-2'}>
              {bloc.lignes.map(([touches, effet]) => (
                <li key={effet} className="flex items-start gap-3 text-[13px]">
                  <span className="flex min-w-[118px] flex-wrap gap-1">
                    {touches.map((t) => (
                      <Kbd key={t}>{t}</Kbd>
                    ))}
                  </span>
                  <span className="text-fg-2">{effet}</span>
                </li>
              ))}
            </ul>
          </div>
        ))}
      </div>
    </Dialog>
  );
}
