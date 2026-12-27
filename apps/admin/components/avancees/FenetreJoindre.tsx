'use client';

import { useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { toast } from 'sonner';
import { reponseSortie } from '@/components/contenu/garde-sortie';
import { FenetreDepot } from '@/components/depot/FenetreDepot';
import type { Limites } from '@/components/transferts/types';
import { Field, Input } from '@/components/ui/Field';
import { ApiError, api } from '@/lib/api';
import { estImage, faireMiniature } from './miniature';
import { CLE_AVANCEES, type Avancees, type LimitesAvancees, type Realisation } from './types';

/** « Joindre une réalisation » : un titre, et des fichiers passés par le dépôt temporaire. */
export function FenetreJoindre({
  depot,
  limites,
  onFermer,
}: {
  depot: Limites;
  limites: LimitesAvancees;
  onFermer: () => void;
}) {
  const qc = useQueryClient();
  const [titre, setTitre] = useState('');
  /** Peut encore se fabriquer quand on clique « Joindre ». */
  const miniature = useRef<Promise<Blob | null>>(Promise.resolve(null));
  const relire = () => void qc.invalidateQueries({ queryKey: CLE_AVANCEES });

  const deCetEnvoi = async (envoiId: string) =>
    (await api<Avancees>('/admin/avancees')).moi.realisations.find((r) => r.envoiId === envoiId);
  const retirer = (id: string) => api(`/admin/avancees/realisations/${id}`, { method: 'DELETE' });

  async function joindre(envoiId: string, signal: AbortSignal) {
    const corps = new FormData();
    corps.append('titre', titre.trim());
    corps.append('envoiId', envoiId);
    const image = await miniature.current;
    if (image) corps.append('miniature', image, 'miniature');
    try {
      const r = await api<Realisation>('/admin/avancees/moi/realisations', { method: 'POST', body: corps });
      await reponseSortie();
      if (signal.aborted) await retirer(r.id).then(relire);
    } catch (e) {
      // Réponse perdue, puis demande rejouée : la réalisation est déjà là.
      const rejouee = e instanceof ApiError && e.status === 409;
      if (rejouee && (await deCetEnvoi(envoiId))) return;
      throw e;
    }
  }

  /** Réponse perdue, puis « Annuler » : la réalisation existe peut-être déjà, et son envoi part avec elle. */
  async function defaire(envoiId: string) {
    try {
      const r = await deCetEnvoi(envoiId);
      await (r ? retirer(r.id) : api(`/admin/transferts/${envoiId}`, { method: 'DELETE' }));
    } catch (e) {
      // 404 : `joindre`, dont la réponse vient d'arriver, l'a déjà retirée.
      if (!(e instanceof ApiError && e.status === 404))
        toast.error('L’envoi est peut-être déjà parti', {
          description: 'Vérifie dans « Tes réalisations », puis dans Transferts, onglet Envoyés, et retire-le.',
        });
    }
    relire();
  }

  return (
    <FenetreDepot
      limites={depot}
      titre="Joindre une réalisation"
      description={`Toute l’équipe peut télécharger les fichiers pendant ${depot.jours} jours. Le titre et la miniature restent.`}
      bouton="Joindre"
      icone="plus"
      saisie={titre.trim() !== ''}
      complet={titre.trim() !== ''}
      // Le titre sert aussi de message dans la page Transferts.
      demande={{ equipe: true, message: titre.trim() }}
      conclure={joindre}
      defaire={defaire}
      onFermer={onFermer}
      onEnvoye={() => {
        toast.success('Réalisation jointe');
        relire();
        onFermer();
      }}
    >
      {({ fichiers, tente }) => (
        <>
          <Field
            label="Titre"
            compteur={`${titre.length} / ${limites.titreMax}`}
            erreur={tente && !titre.trim() && 'Donne un titre à ta réalisation.'}
          >
            {(id) => (
              <Input
                id={id}
                maxLength={limites.titreMax}
                placeholder="Par exemple : le Kirin, version finale"
                value={titre}
                onChange={(e) => setTitre(e.target.value)}
              />
            )}
          </Field>
          {fichiers.length > 0 && (
            <Apercu
              image={fichiers.find(estImage)}
              octetsMax={limites.miniatureMax}
              garder={(m) => (miniature.current = m)}
            />
          )}
        </>
      )}
    </FenetreDepot>
  );
}

/** La miniature, faite dès le choix de la première image. */
function Apercu({
  image,
  octetsMax,
  garder,
}: {
  image: File | undefined;
  octetsMax: number;
  garder: (m: Promise<Blob | null>) => void;
}) {
  const [url, setUrl] = useState<string | null>(null);
  useEffect(() => {
    let adresse: string | null = null;
    let parti = false;
    const fabrique = image ? faireMiniature(image, octetsMax) : Promise.resolve(null);
    garder(fabrique);
    void fabrique.then((b) => {
      if (b && !parti) setUrl((adresse = URL.createObjectURL(b)));
    });
    return () => {
      parti = true;
      setUrl(null);
      if (adresse) URL.revokeObjectURL(adresse);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [image, octetsMax]);

  if (!url) return <p className="help">Ajoute une image pour avoir une miniature : c’est elle qui reste.</p>;
  return (
    <div className="flex items-center gap-4">
      {/* eslint-disable-next-line @next/next/no-img-element */}
      <img src={url} alt="Miniature" className="aspect-[4/3] w-28 flex-none rounded-[6px] border border-border object-cover" />
      <p className="help">La miniature, tirée de la première image.</p>
    </div>
  );
}
