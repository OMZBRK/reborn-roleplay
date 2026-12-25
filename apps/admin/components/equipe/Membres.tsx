'use client';

import { useRouter } from 'next/navigation';
import { useState } from 'react';
import { ChangerGrade, peutChangerGrade } from '@/components/ChangerGrade';
import { MCAvatar } from '@/components/MCAvatar';
import { Badge } from '@/components/ui/Badge';
import { Mot } from '@/components/ui/Button';
import { DataTable, type Colonne } from '@/components/ui/DataTable';
import { InputRecherche } from '@/components/ui/Field';
import { GradeBadge } from '@/components/ui/GradeBadge';
import { Callout, EmptyState } from '@/components/ui/States';
import { Segmented } from '@/components/ui/Tabs';
import { useDroits } from '@/lib/droits';
import { dateHeure, ilYa, pluriel } from '@/lib/format';
import { FAMILLES_GRADES, familleGrade, libelleGrade, rangGrade } from '@/lib/libelles';
import type { MembreEquipe } from '@/lib/types';
import { useEquipe } from './donnees';

/** Au-dessus de Helper, la double authentification est attendue (PANEL_V3 §7). */
const attendue = (m: MembreEquipe) => rangGrade(m.role) > rangGrade('HELPER');

export function Membres() {
  const router = useRouter();
  const { moi, peut } = useDroits();
  const { data, isLoading, error, refetch } = useEquipe();
  const [recherche, setRecherche] = useState('');
  const [sansCode, setSansCode] = useState(false);
  const [cible, setCible] = useState<MembreEquipe | null>(null);

  const sans = (data ?? []).filter((m) => !m.doubleAuth);
  const aRisque = sans.filter(attendue);
  const q = recherche.trim().toLowerCase();
  const lignes = (sansCode ? sans : (data ?? [])).filter(
    (m) => !q || `${m.minecraftUsername} ${libelleGrade(m.role)} ${m.minecraftUuid}`.toLowerCase().includes(q),
  );

  const colonnes: Colonne<MembreEquipe>[] = [
    {
      cle: 'membre',
      titre: 'Membre',
      principal: true,
      rendu: (m) => (
        <span className="who">
          <MCAvatar uuid={m.minecraftUuid} size={26} />
          <span className="min-w-0 truncate">
            {m.minecraftUsername}
            {moi?.id === m.id && <span className="font-normal text-fg-3"> · toi</span>}
          </span>
        </span>
      ),
    },
    { cle: 'grade', titre: 'Grade', serre: true, rendu: (m) => <GradeBadge role={m.role} /> },
    {
      cle: 'code',
      titre: 'Double authentification',
      serre: true,
      rendu: (m) => (
        <Badge ton={m.doubleAuth ? 'succes' : attendue(m) ? 'danger' : 'vide'}>
          <span>
            <span className="md:hidden">Double auth. </span>
            <span className="max-md:lowercase">{m.doubleAuth ? 'Active' : attendue(m) ? 'À activer' : 'Inactive'}</span>
          </span>
        </Badge>
      ),
    },
    {
      cle: 'activite',
      titre: 'Dernière activité',
      serre: true,
      rendu: (m) =>
        m.derniereActivite ? (
          <span title={dateHeure(m.derniereActivite)}>
            <span className="md:hidden">actif </span>
            {ilYa(m.derniereActivite)}
          </span>
        ) : (
          <span className="text-fg-3">
            <span className="md:hidden">actif </span>jamais
          </span>
        ),
    },
  ];
  if (peut('grades.changer')) {
    colonnes.push({
      cle: 'action',
      titre: <span className="sr-only">Action</span>,
      align: 'droite',
      serre: true,
      rendu: (m) =>
        peutChangerGrade(moi, m, true) ? (
          <Mot onClick={() => setCible(m)}>
            <span>
              Changer<span className="max-md:sr-only"> de grade</span>
            </span>
          </Mot>
        ) : null,
    });
  }

  return (
    <>
      {aRisque.length > 0 && (
        <div className="mb-4">
          <Callout ton="attention">
            <b className="font-semibold">{pluriel(aRisque.length, 'compte sensible', 'comptes sensibles')} sans double
            authentification</b>{' '}
            : {aRisque.map((m) => m.minecraftUsername).join(', ')}. Elle s’active dans Réglages.
          </Callout>
        </div>
      )}
      <div className="mb-4 flex flex-wrap items-center gap-3">
        <InputRecherche
          value={recherche}
          onChange={(e) => setRecherche(e.target.value)}
          placeholder="Pseudo ou grade"
          aria-label="Rechercher un membre"
          conteneur="w-full sm:w-80"
        />
        <Segmented
          label="Double authentification"
          valeur={sansCode ? 'sans' : 'tous'}
          onChange={(v) => setSansCode(v === 'sans')}
          options={[
            { valeur: 'tous', label: 'Tous', n: data?.length },
            { valeur: 'sans', label: 'Sans double authentification', n: data && sans.length },
          ]}
        />
      </div>
      <DataTable<MembreEquipe>
        label="Membres de l’équipe"
        colonnes={colonnes}
        groupes={FAMILLES_GRADES.map((f) => {
          const siens = lignes.filter((m) => familleGrade(m.role) === f.code);
          return { cle: f.code, titre: f.label, n: siens.length, lignes: siens };
        })}
        cle={(m) => m.id}
        chargement={isLoading}
        erreur={error as Error | null}
        onReessayer={() => void refetch()}
        onOuvrir={peut('joueurs.voir') ? (m) => router.push(`/players/${m.id}`) : undefined}
        vide={
          <EmptyState
            icone="users"
            titre={q ? `Aucun membre pour « ${recherche.trim()} ».` : sansCode ? 'Tout le monde a la double authentification.' : 'Aucun membre.'}
          />
        }
      />
      {cible && (
        <ChangerGrade
          ouvert
          onFermer={() => setCible(null)}
          cible={{ id: cible.id, pseudo: cible.minecraftUsername, role: cible.role }}
        />
      )}
    </>
  );
}
