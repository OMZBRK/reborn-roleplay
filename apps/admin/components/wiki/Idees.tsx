'use client';

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import Link from 'next/link';
import { useState } from 'react';
import { toast } from 'sonner';
import { useVue } from '@/components/contenu/vue';
import { useAdresse } from '@/components/listes/adresse';
import { Button } from '@/components/ui/Button';
import { Dialog } from '@/components/ui/Dialog';
import { Field, Input, Select, Textarea } from '@/components/ui/Field';
import { PageHeader } from '@/components/ui/PageHeader';
import { Chargement, EmptyState, ErrorState, messageErreur } from '@/components/ui/States';
import { ilYa } from '@/lib/format';
import type { WikiIdea, WikiIdeaStatus } from '@/lib/types';
import { createIdea, listIdeas, updateIdea } from '@/lib/wiki';
import s from './idees.module.css';

const STATUTS: Record<WikiIdeaStatus, string> = {
  PROPOSED: 'Proposées',
  ACCEPTED: 'Acceptées',
  IN_PROGRESS: 'En cours',
  DONE: 'Faites',
  REJECTED: 'Rejetées',
};
const SINGULIER: Record<WikiIdeaStatus, string> = {
  PROPOSED: 'Proposée',
  ACCEPTED: 'Acceptée',
  IN_PROGRESS: 'En cours',
  DONE: 'Faite',
  REJECTED: 'Rejetée',
};
const ORDRE = Object.keys(STATUTS) as WikiIdeaStatus[];
const CLE = ['wiki', 'ideas'];

/** Banque d'idées du staff : cinq colonnes, une seule à la fois au téléphone. */
export function Idees() {
  const qc = useQueryClient();
  const vue = useVue();
  const { lire, ecrire } = useAdresse();
  const [nouvelle, setNouvelle] = useState(false);
  const [survol, setSurvol] = useState<WikiIdeaStatus | null>(null);
  const {
    data = [],
    isLoading,
    error,
    refetch,
  } = useQuery({ queryKey: CLE, queryFn: () => listIdeas() });

  const deplacer = useMutation({
    mutationFn: ({ id, status }: { id: string; status: WikiIdeaStatus }) =>
      updateIdea(id, { status }),
    // La carte change de colonne tout de suite ; un refus la remet à sa place.
    onMutate: async ({ id, status }) => {
      await qc.cancelQueries({ queryKey: CLE });
      const avant = qc.getQueryData<WikiIdea[]>(CLE);
      qc.setQueryData<WikiIdea[]>(CLE, (l) => l?.map((i) => (i.id === id ? { ...i, status } : i)));
      return { avant };
    },
    onError: (e, _v, c) => {
      qc.setQueryData(CLE, c?.avant);
      toast.error('Le statut n’a pas changé', { description: messageErreur(e) });
    },
    onSettled: () => void qc.invalidateQueries({ queryKey: CLE }),
  });
  const changer = (idee: WikiIdea, status: WikiIdeaStatus) =>
    idee.status !== status && deplacer.mutate({ id: idee.id, status });

  const colonne = ORDRE.find((x) => x === lire('colonne')) ?? 'PROPOSED';
  const ouverte = data.find((i) => i.id === lire('idee'));
  const categories = [...new Set(data.flatMap((i) => i.category ?? []))].sort();

  return (
    <div className="page">
      <PageHeader
        titre="Idées"
        sousTitre="Propositions du staff et leur avancement"
        actions={
          <Button variante="primary" icone="plus" onClick={() => setNouvelle(true)}>
            Nouvelle idée
          </Button>
        }
      />
      {error && data.length === 0 ? (
        <ErrorState erreur={error} onReessayer={() => void refetch()} />
      ) : isLoading ? (
        <div className="card p-5">
          <Chargement lignes={5} />
        </div>
      ) : data.length === 0 ? (
        <div className="card">
          <EmptyState
            icone="lightbulb"
            titre="Aucune idée pour le moment."
            action={
              <Button icone="plus" onClick={() => setNouvelle(true)}>
                Proposer une idée
              </Button>
            }
          />
        </div>
      ) : (
        <>
          <Select
            aria-label="Statut affiché"
            className={s.choix}
            value={colonne}
            onChange={(e) => ecrire({ colonne: e.target.value })}
          >
            {ORDRE.map((st) => (
              <option key={st} value={st}>
                {STATUTS[st]} ({data.filter((i) => i.status === st).length})
              </option>
            ))}
          </Select>
          <div className={s.tableau}>
            {ORDRE.map((st) => {
              const siennes = data.filter((i) => i.status === st);
              return (
                <section
                  key={st}
                  className={s.colonne}
                  aria-label={STATUTS[st]}
                  data-affichee={st === colonne || undefined}
                  data-survol={st === survol || undefined}
                  onDragOver={(e) => {
                    e.preventDefault();
                    setSurvol(st);
                  }}
                  onDragLeave={(e) =>
                    !e.currentTarget.contains(e.relatedTarget as Node) && setSurvol(null)
                  }
                  onDrop={(e) => {
                    e.preventDefault();
                    setSurvol(null);
                    const idee = data.find((i) => i.id === e.dataTransfer.getData('text/plain'));
                    if (idee) changer(idee, st);
                  }}
                >
                  <h2>
                    <span className={`badge-dot ${s.point}`} data-statut={st} aria-hidden />
                    {STATUTS[st]}
                    <span>{siennes.length}</span>
                  </h2>
                  {siennes.length === 0 && <p className={s.vide}>Aucune idée</p>}
                  {siennes.map((i) => (
                    <article
                      key={i.id}
                      className={s.carte}
                      draggable
                      onDragStart={(e) => {
                        e.dataTransfer.setData('text/plain', i.id);
                        e.dataTransfer.effectAllowed = 'move';
                      }}
                    >
                      <button
                        type="button"
                        className={s.ouvrir}
                        onClick={() => vue.aller({ idee: i.id })}
                      >
                        {i.title}
                      </button>
                      {i.category && <small>{i.category}</small>}
                      <p>{i.body}</p>
                      <Statut idee={i} onChange={(x) => changer(i, x)} />
                    </article>
                  ))}
                </section>
              );
            })}
          </div>
        </>
      )}
      {ouverte && (
        <Fiche
          idee={ouverte}
          onStatut={(x) => changer(ouverte, x)}
          onFermer={() => vue.aller({ idee: null })}
        />
      )}
      {nouvelle && (
        <Nouvelle
          categories={categories}
          onFermer={() => setNouvelle(false)}
          onAjoutee={() => {
            void qc.invalidateQueries({ queryKey: CLE });
            ecrire({ colonne: null });
          }}
        />
      )}
    </div>
  );
}

const Statut = ({
  idee,
  onChange,
  className = '',
}: {
  idee: WikiIdea;
  onChange: (x: WikiIdeaStatus) => void;
  className?: string;
}) => (
  <Select
    aria-label={`Statut de « ${idee.title} »`}
    className={`${s.statut} ${className}`}
    value={idee.status}
    onChange={(e) => onChange(e.target.value as WikiIdeaStatus)}
  >
    {ORDRE.map((st) => (
      <option key={st} value={st}>
        {SINGULIER[st]}
      </option>
    ))}
  </Select>
);

function Fiche({
  idee,
  onStatut,
  onFermer,
}: {
  idee: WikiIdea;
  onStatut: (x: WikiIdeaStatus) => void;
  onFermer: () => void;
}) {
  return (
    <Dialog
      ouvert
      large
      sansGarde
      onFermer={onFermer}
      titre={idee.title}
      description={[idee.category, ilYa(idee.createdAt)].filter(Boolean).join(' · ')}
      pied={
        <>
          <Statut idee={idee} onChange={onStatut} className="mr-auto" />
          <Button onClick={onFermer}>Fermer</Button>
        </>
      }
    >
      <p className={s.texte}>{idee.body}</p>
      {idee.linkedEntry && (
        <p className="mt-4 text-[14px] text-fg-3">
          Article du wiki{' '}
          <Link className="lien" href={`/wiki?entree=${encodeURIComponent(idee.linkedEntry.id)}`}>
            {idee.linkedEntry.title}
          </Link>
        </p>
      )}
    </Dialog>
  );
}

function Nouvelle({
  categories,
  onFermer,
  onAjoutee,
}: {
  categories: string[];
  onFermer: () => void;
  onAjoutee: () => void;
}) {
  const [titre, setTitre] = useState('');
  const [categorie, setCategorie] = useState('');
  const [texte, setTexte] = useState('');
  const [tente, setTente] = useState(false);
  const sansTitre = tente && titre.trim() === '';
  const sansTexte = tente && texte.trim() === '';
  const ajouter = useMutation({
    mutationFn: () =>
      createIdea({
        title: titre.trim(),
        body: texte.trim(),
        category: categorie.trim() || undefined,
      }),
    onSuccess: () => {
      toast.success('Idée ajoutée');
      onAjoutee();
      onFermer();
    },
    onError: (e) => toast.error('L’idée n’est pas ajoutée', { description: messageErreur(e) }),
  });
  return (
    <Dialog
      ouvert
      onFermer={onFermer}
      titre="Nouvelle idée"
      pied={
        <>
          <Button variante="ghost" onClick={onFermer}>
            Annuler
          </Button>
          <Button
            variante="primary"
            type="submit"
            form="nouvelle-idee"
            enCours={ajouter.isPending}
          >
            Ajouter
          </Button>
        </>
      }
    >
      <form
        id="nouvelle-idee"
        className="flex flex-col gap-4"
        onSubmit={(e) => {
          e.preventDefault();
          setTente(true);
          if (titre.trim() && texte.trim() && !ajouter.isPending) ajouter.mutate();
        }}
      >
        <Field label="Titre" erreur={sansTitre && 'Écris un titre.'}>
          {(id) => (
            <Input
              id={id}
              data-autofocus
              maxLength={200}
              aria-required="true"
              aria-invalid={sansTitre || undefined}
              value={titre}
              onChange={(e) => setTitre(e.target.value)}
            />
          )}
        </Field>
        <Field label="Catégorie (facultatif)">
          {(id) => (
            <>
              <Input
                id={id}
                list={`${id}-l`}
                maxLength={80}
                placeholder="Ex. : Événement, Technique, Carte"
                value={categorie}
                onChange={(e) => setCategorie(e.target.value)}
              />
              <datalist id={`${id}-l`}>
                {categories.map((c) => (
                  <option key={c} value={c} />
                ))}
              </datalist>
            </>
          )}
        </Field>
        <Field label="Description" erreur={sansTexte && 'Écris une description.'}>
          {(id) => (
            <Textarea
              id={id}
              rows={5}
              aria-required="true"
              aria-invalid={sansTexte || undefined}
              value={texte}
              onChange={(e) => setTexte(e.target.value)}
            />
          )}
        </Field>
      </form>
    </Dialog>
  );
}
