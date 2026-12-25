'use client';

import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useRouter } from 'next/navigation';
import type { RaisonDoubleAuth } from '@/components/console/types';
import { Button, ButtonLink } from '@/components/ui/Button';
import { Callout } from '@/components/ui/States';
import { fermerSession } from '@/lib/api';
import { getScopes } from '@/lib/files';
import type { FileScopesResponse } from '@/lib/types';

/** Réponse de `GET /v1/files/scopes` : `raison`, absente d'une API plus ancienne. */
type Scopes = FileScopesResponse & { raison?: RaisonDoubleAuth | null };

/** Ce qui manque à cette session pour modifier un fichier, null si rien (même lecture que la page). */
export function useSansEcriture(): RaisonDoubleAuth | null {
  const scopes = useQuery<Scopes>({ queryKey: ['files', 'scopes'], queryFn: getScopes });
  return scopes.data?.raison ?? null;
}

/** Même message et mêmes boutons que sous la console : les fichiers restent lisibles. */
export function DoubleAuthRequise({ raison }: { raison: RaisonDoubleAuth }) {
  const router = useRouter();
  const qc = useQueryClient();
  return (
    <div className="p-3">
      <Callout ton="neutre" icone="lock">
        <div className="flex flex-wrap items-center gap-3">
          <span>
            {raison === 'a_activer'
              ? 'Active la double authentification pour modifier les fichiers.'
              : 'Reconnecte-toi avec ton code à six chiffres pour modifier les fichiers.'}
          </span>
          {raison === 'a_activer' ? (
            <ButtonLink href="/settings" variante="primary" taille="sm">
              Activer
            </ButtonLink>
          ) : (
            <Button
              variante="primary"
              taille="sm"
              onClick={() => {
                void fermerSession();
                qc.clear();
                router.replace('/');
              }}
            >
              Se reconnecter
            </Button>
          )}
        </div>
      </Callout>
    </div>
  );
}
