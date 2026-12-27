'use client';

import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useEffect, useState } from 'react';
import { toast } from 'sonner';
import { Button } from '@/components/ui/Button';
import { Field, Textarea } from '@/components/ui/Field';
import { messageErreur } from '@/components/ui/States';
import { api } from '@/lib/api';
import { useBrouillon } from '@/lib/brouillons';
import { Anciennete } from './CarteMembre';
import { CLE_AVANCEES, type Avancees, type LimitesAvancees, type Membre } from './types';
import { Vignettes, type Ouvrir } from './Vignettes';

/** Ma carte : un seul champ à remplir, et de quoi montrer ce que j'ai fait. */
export function MaCarte({
  moi,
  limites,
  maintenant,
  ouvertureDepot,
  onJoindre,
  onOuvrir,
  onTout,
}: {
  moi: Membre;
  limites: LimitesAvancees;
  maintenant: number;
  ouvertureDepot: boolean;
  onJoindre: () => void;
  onOuvrir: Ouvrir;
  onTout: (m: Membre) => void;
}) {
  const qc = useQueryClient();
  const [brouillon, garder] = useBrouillon('avancees');
  /** null : rien de changé. Un texte vidé en est un, que le brouillon ne garde pas. */
  const [saisie, setSaisie] = useState<string | null>(brouillon || null);
  const texte = saisie ?? moi.texte;
  const change = texte.trim() !== moi.texte;

  function ecrire(t: string | null) {
    setSaisie(t);
    garder(t ?? '');
  }
  // Revenu au texte enregistré, rien n'est changé : la saisie masquerait un texte écrit depuis un autre appareil.
  useEffect(() => {
    if (saisie === moi.texte) ecrire(null);
  });

  const enregistrer = useMutation({
    mutationFn: () => api<Membre>('/admin/avancees/moi', { method: 'PATCH', body: { texte } }),
    onSuccess: (m) => {
      qc.setQueryData<Avancees>(CLE_AVANCEES, (d) => d && { ...d, moi: m });
      ecrire(null);
      toast.success('Enregistré');
      // Une relecture partie avant reposerait l'ancien texte : elle est remplacée.
      void qc.invalidateQueries({ queryKey: CLE_AVANCEES });
    },
  });
  const envoyer = () => change && !enregistrer.isPending && enregistrer.mutate();

  return (
    <section className="card grid gap-x-8 gap-y-6 px-4 py-4 sm:px-5 lg:grid-cols-[minmax(0,1fr)_360px]" aria-label="Ma carte">
      <form
        className="flex flex-col gap-3"
        onSubmit={(e) => {
          e.preventDefault();
          envoyer();
        }}
      >
        <Field
          label="Sur quoi travailles-tu ?"
          compteur={`${texte.length} / ${limites.texteMax}`}
          erreur={enregistrer.error && messageErreur(enregistrer.error)}
        >
          {(id) => (
            <Textarea
              id={id}
              rows={3}
              maxLength={limites.texteMax}
              readOnly={enregistrer.isPending}
              placeholder="Par exemple : les toits du quartier est de Konoha"
              value={texte}
              onChange={(e) => ecrire(e.target.value)}
              // Une espace en trop n'est pas un changement non plus.
              onBlur={() => !change && ecrire(null)}
              onKeyDown={(e) => {
                if (e.key !== 'Enter' || e.shiftKey) return;
                e.preventDefault();
                envoyer();
              }}
            />
          )}
        </Field>
        <div className="flex flex-wrap items-center gap-x-4 gap-y-2">
          <Button type="submit" variante="primary" raccourci="Entrée" disabled={!change} enCours={enregistrer.isPending}>
            Enregistrer
          </Button>
          {change ? (
            <span className="help">Pas encore enregistré.</span>
          ) : (
            <Anciennete depuis={moi.depuis} maintenant={maintenant} />
          )}
        </div>
      </form>

      <div className="flex flex-col gap-3">
        <h2 className="label">Tes réalisations</h2>
        {moi.realisations.length > 0 ? (
          <Vignettes membre={moi} onOuvrir={onOuvrir} onTout={onTout} />
        ) : (
          <p className="help">Montre à l’équipe ce que tu as fini : une image, un modèle, un son…</p>
        )}
        <Button icone="plus" className="self-start" enCours={ouvertureDepot} onClick={onJoindre}>
          Joindre une réalisation
        </Button>
      </div>
    </section>
  );
}
