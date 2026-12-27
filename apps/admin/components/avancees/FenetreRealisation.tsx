'use client';

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { AvertissementJar, LigneFichier, telechargerFichier } from '@/components/depot/Fichier';
import { Button } from '@/components/ui/Button';
import { Dialog, useConfirm } from '@/components/ui/Dialog';
import { Chargement, ErrorState, messageErreur } from '@/components/ui/States';
import { ApiError, api } from '@/lib/api';
import { useDroits } from '@/lib/droits';
import { dateHeure, dateJour, duree } from '@/lib/format';
import { CLE_AVANCEES, type Membre, type Realisation } from './types';
import { Miniature, Vignette, type Ouvrir } from './Vignettes';

/** Une réalisation : sa miniature, et ses fichiers tant qu'ils sont là. */
export function FenetreRealisation({ r, membre, onFermer }: { r: Realisation; membre: Membre; onFermer: () => void }) {
  const qc = useQueryClient();
  const { confirmer } = useConfirm();
  const { moi, peut } = useDroits();
  const mienne = membre.id === moi?.id;
  const relire = () => qc.invalidateQueries({ queryKey: CLE_AVANCEES });
  /** Effacée ou retirée depuis l'ouverture : la page se relit, cette fenêtre non. */
  const fermerSiPartie = (e: unknown) => e instanceof ApiError && e.status === 404 && onFermer();

  const telecharger = useMutation({
    mutationFn: (f: Realisation['fichiers'][number]) => telechargerFichier(r.envoiId!, f),
    onError: (e, f) => {
      toast.error('Téléchargement impossible', { description: `${f.nom} : ${messageErreur(e)}` });
      void relire();
      fermerSiPartie(e);
    },
  });
  const retirer = useMutation({
    mutationFn: () => api(`/admin/avancees/realisations/${r.id}`, { method: 'DELETE' }),
    onSuccess: () => {
      toast.success('Réalisation retirée');
      onFermer();
    },
    onError: (e) => {
      toast.error('Impossible', { description: messageErreur(e) });
      fermerSiPartie(e);
    },
    onSettled: relire,
  });

  async function demanderRetrait() {
    const oui = await confirmer({
      titre: 'Retirer cette réalisation ?',
      message: `Sa miniature et ses fichiers seront effacés pour tout le monde.${mienne ? '' : ' Ce sera inscrit au journal.'}`,
      confirmer: 'Retirer',
      danger: true,
    });
    if (oui) retirer.mutate();
  }

  return (
    <Dialog
      ouvert
      onFermer={onFermer}
      titre={<span className="[overflow-wrap:anywhere]">{r.titre}</span>}
      description={
        <span title={dateHeure(r.creeLe)}>
          {membre.pseudo}, le {dateJour(r.creeLe)}
        </span>
      }
      pied={
        <>
          {(mienne || peut('grades.changer')) && (
            <Button
              variante="danger"
              icone="trash-2"
              className="mr-auto"
              enCours={retirer.isPending}
              onClick={() => void demanderRetrait()}
            >
              Retirer
            </Button>
          )}
          <Button onClick={onFermer}>Fermer</Button>
        </>
      }
    >
      {r.miniature && <Miniature r={r} className="max-h-[45dvh] w-full rounded-[8px] bg-background object-contain" />}
      {r.fichiers.length > 0 ? (
        <div>
          <ul className="border-t border-line">
            {r.fichiers.map((f) => (
              <LigneFichier
                key={f.id}
                f={f}
                enTelechargement={telecharger.isPending ? telecharger.variables.id : null}
                onTelecharger={() => telecharger.mutate(f)}
              />
            ))}
          </ul>
          <AvertissementJar fichiers={r.fichiers} />
          {r.expireLe && (
            <p className="help mt-3" title={dateHeure(r.expireLe)}>
              Les fichiers s’effacent dans {duree(Date.parse(r.expireLe) - Date.now())}
              {r.miniature && ', la miniature reste'}.
            </p>
          )}
        </div>
      ) : (
        <p className="help">Fichiers effacés{r.miniature && ', la miniature reste'}.</p>
      )}
    </Dialog>
  );
}

/** Toutes les réalisations d'un membre. */
export function FenetreTout({
  membre,
  max,
  onOuvrir,
  onFermer,
}: {
  membre: Membre;
  max: number;
  onOuvrir: Ouvrir;
  onFermer: () => void;
}) {
  const { data, error, refetch } = useQuery({
    queryKey: [...CLE_AVANCEES, membre.id],
    queryFn: () => api<Realisation[]>(`/admin/avancees/membres/${membre.id}/realisations`),
  });
  return (
    <Dialog
      ouvert
      large
      onFermer={onFermer}
      titre="Toutes les réalisations"
      description={`${membre.pseudo}. Les ${max} dernières sont gardées.`}
    >
      {error && <ErrorState erreur={error} onReessayer={() => void refetch()} />}
      {!data && !error && <Chargement />}
      <ul className="grid grid-cols-2 gap-x-3 gap-y-4 sm:grid-cols-3">
        {data?.map((r) => (
          <li key={r.id} className="min-w-0">
            <Vignette r={r} onClick={() => onOuvrir(r, membre)} />
            <p className="mt-1.5 truncate text-[13px] text-fg">{r.titre}</p>
            <p className="help">{dateJour(r.creeLe)}</p>
          </li>
        ))}
      </ul>
    </Dialog>
  );
}
