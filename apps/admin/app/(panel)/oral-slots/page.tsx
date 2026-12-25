'use client';

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import Link from 'next/link';
import { useState } from 'react';
import { toast } from 'sonner';
import { Garde } from '@/components/Garde';
import { Badge } from '@/components/ui/Badge';
import { Button, Mot } from '@/components/ui/Button';
import { Card } from '@/components/ui/Card';
import { DataTable, type Colonne, type GroupeLignes } from '@/components/ui/DataTable';
import { useConfirm } from '@/components/ui/Dialog';
import { Field, Input } from '@/components/ui/Field';
import { PageHeader } from '@/components/ui/PageHeader';
import { EmptyState, messageErreur } from '@/components/ui/States';
import { api } from '@/lib/api';
import { heureCourte, jourCourt, jourLong } from '@/lib/candidature';
import { valeurDate } from '@/lib/douane';
import type { TonBadge } from '@/lib/statuts';
import type { OralSlot } from '@/lib/types';

/**
 * Joueurs › Anciens créneaux (pool global) : un candidat par créneau de test
 * oral. Page temporaire, servie pendant la transition et supprimée à la mise
 * en service de la douane en jeu. Les jours passés sont ensemble, repliés, en bas.
 */

const STATUT_CRENEAU: Record<OralSlot['status'], { label: string; ton: TonBadge }> = {
  OPEN: { label: 'Libre', ton: 'vide' },
  BOOKED: { label: 'Réservé', ton: 'info' },
  DONE: { label: 'Passé', ton: 'succes' },
  CANCELLED: { label: 'Annulé', ton: 'neutre' },
};

export default function AnciensCreneauxPage() {
  return (
    <Garde capacites={['douane.organiser']}>
      <Creneaux />
    </Garde>
  );
}

function Creneaux() {
  const qc = useQueryClient();
  const { confirmer } = useConfirm();
  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['admin', 'oral-slots'],
    queryFn: () => api<OralSlot[]>('/admin/oral-slots'),
    refetchInterval: 10_000,
  });

  // Ouverture : une date, une heure de départ, un nombre de créneaux consécutifs.
  const [date, setDate] = useState('');
  const [time, setTime] = useState('20:00');
  const [count, setCount] = useState(4);
  const [durationMin, setDurationMin] = useState(30);
  const [erreur, setErreur] = useState<string | null>(null);

  const openMut = useMutation({
    mutationFn: (slots: { startAt: string; durationMin: number }[]) =>
      api<{ created: number }>('/admin/oral-slots', { method: 'POST', body: { slots } }),
    onSuccess: (res) => {
      qc.invalidateQueries({ queryKey: ['admin', 'oral-slots'] });
      toast.success(`${res.created} créneau${res.created > 1 ? 'x' : ''} ouvert${res.created > 1 ? 's' : ''}`);
    },
    onError: (e) => toast.error('Créneaux non ouverts', { description: messageErreur(e) }),
  });
  const cancelMut = useMutation({
    mutationFn: (id: string) => api(`/admin/oral-slots/${id}/cancel`, { method: 'PATCH' }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['admin', 'oral-slots'] });
      toast.success('Créneau annulé');
    },
    onError: (e) => toast.error('Échec', { description: messageErreur(e) }),
  });
  const doneMut = useMutation({
    mutationFn: (id: string) => api(`/admin/oral-slots/${id}/done`, { method: 'PATCH', body: {} }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['admin', 'oral-slots'] });
      toast.success('Oral clôturé');
    },
    onError: (e) => toast.error('Échec', { description: messageErreur(e) }),
  });

  function ouvrir() {
    const base = new Date(`${date}T${time}`);
    if (Number.isNaN(base.getTime())) {
      setErreur(date ? 'Heure à renseigner.' : 'Date à renseigner.');
      return;
    }
    openMut.mutate(
      Array.from({ length: count }, (_, i) => ({
        startAt: new Date(base.getTime() + i * durationMin * 60_000).toISOString(),
        durationMin,
      })),
    );
  }

  async function annuler(s: OralSlot) {
    const ok =
      s.status === 'OPEN' ||
      (await confirmer({
        titre: 'Annuler ce créneau réservé ?',
        message: 'Le candidat perd sa place.',
        confirmer: 'Annuler le créneau',
        annuler: 'Garder',
        danger: true,
      }));
    if (ok) cancelMut.mutate(s.id);
  }

  const colonnes: Colonne<OralSlot>[] = [
    {
      cle: 'heure',
      titre: 'Heure',
      principal: true,
      serre: true,
      rendu: (s) => (
        <span className="tabular">
          {valeurDate(new Date(s.startAt)) < valeurDate(new Date()) && `${jourCourt(s.startAt)}, `}
          {heureCourte(s.startAt)} <span className="font-normal text-fg-3">· {s.durationMin} min</span>
        </span>
      ),
    },
    {
      cle: 'candidat',
      titre: 'Candidat',
      souple: true,
      rendu: (s) =>
        s.bookedBy ? (
          <span className="text-fg">{s.bookedBy.displayName ?? s.bookedBy.minecraftUsername}</span>
        ) : (
          <span className="text-fg-3 max-md:hidden">—</span>
        ),
    },
    {
      cle: 'statut',
      titre: 'Statut',
      serre: true,
      rendu: (s) => <Badge ton={STATUT_CRENEAU[s.status].ton}>{STATUT_CRENEAU[s.status].label}</Badge>,
    },
    {
      cle: 'actions',
      titre: 'Action',
      align: 'droite',
      serre: true,
      rendu: (s) =>
        s.status === 'OPEN' || s.status === 'BOOKED' ? (
          <span className="inline-flex gap-2">
            {s.status === 'BOOKED' && (
              <Mot
                disabled={doneMut.isPending}
                enCours={doneMut.isPending && doneMut.variables === s.id}
                onClick={() => doneMut.mutate(s.id)}
              >
                Clôturer l’oral
              </Mot>
            )}
            <Mot
              ton="danger"
              disabled={cancelMut.isPending}
              enCours={cancelMut.isPending && cancelMut.variables === s.id}
              onClick={() => void annuler(s)}
            >
              Annuler
            </Mot>
          </span>
        ) : null,
    },
  ];

  return (
    <div className="page">
      <PageHeader
        titre="Anciens créneaux"
        sousTitre={
          <>
            Un candidat par créneau · remplacés par les{' '}
            <Link href="/douane" className="lien">
              séances de douane
            </Link>
          </>
        }
      />

      <Card titre="Ouvrir des créneaux" className="mb-6">
        <form
          noValidate
          className="grid grid-cols-2 items-start gap-4 sm:flex sm:flex-wrap"
          onSubmit={(e) => {
            e.preventDefault();
            ouvrir();
          }}
        >
          <Field label="Date" erreur={!date && erreur}>
            {(id) => (
              <Input
                id={id}
                type="date"
                value={date}
                aria-invalid={(!date && !!erreur) || undefined}
                onChange={(e) => {
                  setDate(e.target.value);
                  setErreur(null);
                }}
              />
            )}
          </Field>
          <Field label="Heure de début" erreur={!!date && erreur}>
            {(id) => (
              <Input
                id={id}
                type="time"
                value={time}
                aria-invalid={(!!date && !!erreur) || undefined}
                onChange={(e) => {
                  setTime(e.target.value);
                  setErreur(null);
                }}
              />
            )}
          </Field>
          <Field label="Nombre">
            {(id) => (
              <Input
                id={id}
                type="number"
                min={1}
                max={32}
                className="sm:!w-24"
                value={count}
                onChange={(e) => setCount(Math.max(1, Math.min(32, Number(e.target.value))))}
              />
            )}
          </Field>
          <Field label="Durée (min)">
            {(id) => (
              <Input
                id={id}
                type="number"
                min={5}
                max={180}
                step={5}
                className="sm:!w-24"
                value={durationMin}
                onChange={(e) => setDurationMin(Math.max(5, Math.min(180, Number(e.target.value))))}
              />
            )}
          </Field>
          <Button type="submit" enCours={openMut.isPending} className="max-sm:col-span-2 sm:mt-[27px]">
            Ouvrir {count} créneau{count > 1 ? 'x' : ''}
          </Button>
        </form>
      </Card>

      <DataTable<OralSlot>
        label="Créneaux"
        colonnes={colonnes}
        groupes={data && data.length > 0 ? grouperParJour(data) : undefined}
        lignes={[]}
        cle={(s) => s.id}
        chargement={isLoading}
        erreur={error as Error | null}
        onReessayer={() => void refetch()}
        estAttenue={(s) => s.status === 'DONE' || s.status === 'CANCELLED'}
        vide={<EmptyState icone="clock" titre="Aucun créneau ouvert." />}
      />
    </div>
  );
}

/** Un groupe par jour à venir (heure de Paris), puis les jours passés, dans un seul groupe replié. */
function grouperParJour(slots: OralSlot[]): GroupeLignes<OralSlot>[] {
  const aujourdhui = valeurDate(new Date());
  const parJour = new Map<string, OralSlot[]>();
  for (const s of [...slots].sort((a, b) => a.startAt.localeCompare(b.startAt))) {
    const jour = valeurDate(new Date(s.startAt));
    parJour.set(jour, [...(parJour.get(jour) ?? []), s]);
  }
  const groupes = [...parJour.entries()].map(([jour, lignes]) => ({
    cle: jour,
    titre: <span className="inline-block first-letter:uppercase">{jourLong(lignes[0]!.startAt)}</span>,
    n: lignes.length,
    lignes,
  }));
  const passes = groupes
    .filter((g) => g.cle < aujourdhui)
    .reverse()
    .flatMap((g) => g.lignes);
  return [
    ...groupes.filter((g) => g.cle >= aujourdhui),
    { cle: 'passes', titre: 'Passés', n: passes.length, lignes: passes, replie: true },
  ];
}
