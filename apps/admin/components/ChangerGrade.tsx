'use client';

import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useId, useState } from 'react';
import { toast } from 'sonner';
import { api } from '@/lib/api';
import { useDroits } from '@/lib/droits';
import { LIBELLES_GRADES, ORDRE_GRADES, rangGrade } from '@/lib/libelles';
import type { Role } from '@/lib/types';
import { EffetGrade } from './equipe/EffetGrade';
import { gradesParFamille, useGrades } from './equipe/donnees';
import { Button } from './ui/Button';
import { Dialog } from './ui/Dialog';
import { Field, Textarea } from './ui/Field';
import { GradeBadge } from './ui/GradeBadge';
import { messageErreur } from './ui/States';

/** Bornes du motif (ChangeRoleDto côté API). */
const MOTIF_MIN = 3;
const MOTIF_MAX = 500;

/**
 * Fenêtre « Changer de grade » : les grades rangés par famille, ce que le choix
 * ouvre et ferme par rapport au grade actuel, le motif, Entrée.
 * Ne propose que des grades strictement inférieurs au sien (jamais
 * Propriétaire) ; l'API refuse le reste (pas de changement de son propre
 * grade, ni d'un pair ou d'un supérieur) et inscrit chaque changement au
 * journal, motif compris.
 */
export function peutChangerGrade(
  moi: { id: string; role: string } | undefined,
  cible: { id: string; role: string },
  aCapacite: boolean,
): boolean {
  if (!moi || !aCapacite || moi.id === cible.id) return false;
  return rangGrade(cible.role) < rangGrade(moi.role);
}

export function ChangerGrade({
  ouvert,
  onFermer,
  onRetour,
  cible,
}: {
  ouvert: boolean;
  onFermer: () => void;
  /** Étape précédente (« Ajouter un membre ») : « Retour » remplace « Annuler ». */
  onRetour?: () => void;
  cible: { id: string; pseudo: string; role: Role };
}) {
  const qc = useQueryClient();
  const { moi } = useDroits();
  const { data: grades } = useGrades();
  const idForm = useId();
  const [choix, setChoix] = useState<Role | null>(null);
  const [motif, setMotif] = useState('');
  /** Envoi demandé trop tôt : la consigne s'affiche sous ce qui manque. */
  const [tente, setTente] = useState(false);
  const monRang = rangGrade(moi?.role);
  const options = ORDRE_GRADES.filter((r) => rangGrade(r) < monRang && r !== 'OWNER');

  function fermer() {
    setChoix(null);
    setMotif('');
    setTente(false);
    onFermer();
  }

  const mut = useMutation({
    mutationFn: (v: { role: Role; motif: string }) =>
      api(`/admin/players/${cible.id}/role`, { method: 'PATCH', body: v }),
    onSuccess: (_d, v) => {
      for (const cle of ['players', 'equipe', 'grades', 'audit']) {
        qc.invalidateQueries({ queryKey: ['admin', cle] });
      }
      toast.success(`${cible.pseudo} passe ${LIBELLES_GRADES[v.role]}`, {
        description: 'Le changement et son motif sont inscrits au journal.',
      });
      fermer();
    },
    onError: (e) => toast.error('Grade non changé', { description: messageErreur(e) }),
  });

  const motifPret = motif.trim().length >= MOTIF_MIN;

  function envoyer() {
    if (choix && motifPret && !mut.isPending) mut.mutate({ role: choix, motif: motif.trim() });
    else setTente(true);
  }

  return (
    <Dialog
      ouvert={ouvert}
      onFermer={fermer}
      large
      titre={`Changer le grade de ${cible.pseudo}`}
      description={
        <span className="flex flex-wrap items-center gap-2">
          Grade actuel <GradeBadge role={cible.role} />
        </span>
      }
      pied={
        <>
          <Button variante="ghost" onClick={onRetour ?? fermer}>
            {onRetour ? 'Retour' : 'Annuler'}
          </Button>
          {/* Bouton d'envoi du formulaire (attribut form) : Entrée valide depuis les choix. */}
          <Button
            type="submit"
            form={idForm}
            variante="primary"
            enCours={mut.isPending}
            raccourci="Entrée"
          >
            {choix ? `Donner le grade ${LIBELLES_GRADES[choix]}` : 'Donner le grade'}
          </Button>
        </>
      }
    >
      <form
        id={idForm}
        className="flex flex-col gap-4"
        onSubmit={(e) => {
          e.preventDefault();
          envoyer();
        }}
      >
        <fieldset className="flex flex-col gap-3 md:gap-2">
          <legend className="sr-only">Nouveau grade</legend>
          {gradesParFamille(options).map((f) => (
            <div key={f.code} className="grid items-center gap-x-4 gap-y-1.5 md:grid-cols-[116px_minmax(0,1fr)]">
              <span className="text-[13px] text-fg-3">{f.label}</span>
              <div className="flex flex-wrap gap-2">
                {f.grades.map((r) => (
                  <label
                    key={r}
                    className={`gopt items-center gap-2.5 px-3 py-2 pointer-coarse:min-h-11 ${
                      r === cible.role ? 'pointer-events-none border-dashed text-fg-3' : ''
                    }`}
                  >
                    <input
                      type="radio"
                      name="grade"
                      className="mt-0"
                      value={r}
                      checked={choix === r}
                      disabled={r === cible.role}
                      onChange={() => setChoix(r)}
                    />
                    <span className="whitespace-nowrap font-medium">
                      {LIBELLES_GRADES[r]}
                      {r === cible.role && <span className="font-normal"> · actuel</span>}
                    </span>
                  </label>
                ))}
              </div>
            </div>
          ))}
          {tente && !choix && (
            <p className="error-text" role="alert">
              Choisis un grade.
            </p>
          )}
        </fieldset>
        {choix && <EffetGrade de={cible.role} vers={choix} grades={grades} />}
        <Field
          label="Motif, inscrit au journal"
          compteur={`${motif.trim().length} / ${MOTIF_MAX}`}
          erreur={tente && !motifPret && `Écris le motif (${MOTIF_MIN} caractères au moins).`}
        >
          {(id) => (
            <Textarea
              id={id}
              rows={2}
              className="min-h-16"
              maxLength={MOTIF_MAX}
              aria-required="true"
              aria-invalid={(tente && !motifPret) || undefined}
              value={motif}
              placeholder="Ex. : rejoint l’équipe d’accueil après sa période d’essai."
              onChange={(e) => setMotif(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter' && !e.shiftKey) {
                  e.preventDefault();
                  envoyer();
                }
              }}
            />
          )}
        </Field>
      </form>
    </Dialog>
  );
}
