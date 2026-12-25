'use client';

import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { useEffect, useState } from 'react';
import { ChangerGrade, peutChangerGrade } from '@/components/ChangerGrade';
import { MCAvatar } from '@/components/MCAvatar';
import { Dialog } from '@/components/ui/Dialog';
import { InputRecherche } from '@/components/ui/Field';
import { GradeBadge } from '@/components/ui/GradeBadge';
import { Icone } from '@/components/ui/Icone';
import { Chargement, EmptyState, ErrorState } from '@/components/ui/States';
import { api } from '@/lib/api';
import { useDroits } from '@/lib/droits';
import { estStaff } from '@/lib/libelles';
import type { PlayerListItem } from '@/lib/types';

/** « Ajouter un membre » : trouver le joueur, puis son grade et le motif (ChangerGrade). */
export function AjouterMembre({ onFermer }: { onFermer: () => void }) {
  const { moi, peut } = useDroits();
  const [saisie, setSaisie] = useState('');
  const [q, setQ] = useState('');
  const [choisi, setChoisi] = useState<PlayerListItem | null>(null);

  useEffect(() => {
    const t = window.setTimeout(() => setQ(saisie.trim()), 250);
    return () => window.clearTimeout(t);
  }, [saisie]);

  const { data, isLoading, isFetching, error, refetch } = useQuery({
    queryKey: ['admin', 'players', 'search', 'ajout', q],
    queryFn: () => {
      const p = new URLSearchParams({ take: '30' });
      if (q) p.set('q', q);
      return api<PlayerListItem[]>(`/admin/players/search?${p.toString()}`);
    },
    placeholderData: keepPreviousData,
  });
  // Sans recherche : les derniers connectés qui ne sont pas déjà dans l'équipe.
  const comptes = q ? data : data?.filter((j) => !estStaff(j.role));
  const possible = (j: PlayerListItem) => peutChangerGrade(moi, j, peut('grades.changer'));

  if (choisi) {
    return (
      <ChangerGrade
        ouvert
        onFermer={onFermer}
        onRetour={() => setChoisi(null)}
        cible={{ id: choisi.id, pseudo: choisi.minecraftUsername, role: choisi.role }}
      />
    );
  }

  return (
    <Dialog ouvert onFermer={onFermer} large titre="Ajouter un membre" description="Choisis le joueur, puis son grade.">
      <form
        onSubmit={(e) => {
          e.preventDefault();
          // Entrée prend le premier résultat, une fois la recherche à jour.
          const premier = comptes?.find(possible);
          if (premier && q && q === saisie.trim() && !isFetching) setChoisi(premier);
        }}
      >
        <InputRecherche
          grand
          data-autofocus
          value={saisie}
          onChange={(e) => setSaisie(e.target.value)}
          placeholder="Pseudo, Discord ou UUID"
          aria-label="Rechercher un joueur"
          maxLength={128}
        />
      </form>
      {/* Hauteur fixe : le champ ne bouge pas quand la liste change. */}
      <div className="h-[min(440px,52dvh)] flex-none overflow-y-auto">
        {isLoading ? (
          <Chargement lignes={4} />
        ) : error ? (
          <ErrorState erreur={error} onReessayer={() => void refetch()} />
        ) : comptes?.length === 0 ? (
          <EmptyState icone="users" titre={q ? `Aucun compte pour « ${q} ».` : 'Cherche un joueur.'} aide="Le joueur doit s’être connecté une fois au launcher." />
        ) : (
          <ul aria-label={q ? 'Comptes trouvés' : 'Derniers comptes connectés'}>
            {comptes?.map((j) => (
              <li key={j.id} className="border-b border-line last:border-0">
                <button
                  type="button"
                  disabled={!possible(j)}
                  onClick={() => setChoisi(j)}
                  title={possible(j) ? undefined : moi?.id === j.id ? 'Ton propre grade ne se change pas' : 'Grade égal ou supérieur au tien'}
                  className="flex min-h-13 w-full items-center gap-3 rounded-[8px] px-3 py-1.5 text-left hover:bg-surface-2 disabled:bg-transparent disabled:opacity-50"
                >
                  <MCAvatar uuid={j.minecraftUuid} size={28} />
                  <span className="min-w-0 flex-1 leading-[1.35]">
                    <span className="block truncate font-medium text-fg">{j.minecraftUsername}</span>
                    {j.discordUsername && <span className="block truncate text-[13px] text-fg-3">@{j.discordUsername}</span>}
                  </span>
                  {j.banned && (
                    <span className="pill" data-ton="danger">
                      Banni
                    </span>
                  )}
                  <GradeBadge role={j.role} />
                  <Icone nom="chevron-right" taille={16} className="flex-none text-fg-3" />
                </button>
              </li>
            ))}
          </ul>
        )}
      </div>
    </Dialog>
  );
}
