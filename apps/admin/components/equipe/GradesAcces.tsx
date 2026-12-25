'use client';

import Link from 'next/link';
import { useState } from 'react';
import { MCAvatar } from '@/components/MCAvatar';
import { Mot } from '@/components/ui/Button';
import { SectionTitre } from '@/components/ui/Card';
import { GradeBadge } from '@/components/ui/GradeBadge';
import { Icone } from '@/components/ui/Icone';
import { Chargement, ErrorState } from '@/components/ui/States';
import { Segmented } from '@/components/ui/Tabs';
import { useDroits } from '@/lib/droits';
import { pluriel } from '@/lib/format';
import { FAMILLES_GRADES } from '@/lib/libelles';
import type { GradeEquipe, MembreEquipe, Role } from '@/lib/types';
import { ComparerGrades } from './ComparerGrades';
import { METIER_GRADES, accesDe, parTheme, resumer } from './acces';
import { useEquipe, useGrades } from './donnees';

/** Onglet « Grades et accès » : chaque grade, son métier, ses accès ; et deux grades côte à côte. */
export function GradesAcces() {
  const { moi } = useDroits();
  const { data: grades, isLoading, error, refetch } = useGrades();
  const { data: membres } = useEquipe();
  const [vue, setVue] = useState<'liste' | 'comparer'>('liste');
  const [ouverts, setOuverts] = useState<ReadonlySet<Role>>(new Set());
  const [paire, setPaire] = useState<[Role, Role]>(['HELPER', 'MODERATOR']);

  if (isLoading) return <Chargement lignes={5} />;
  if (error || !grades) return <ErrorState erreur={error} onReessayer={() => void refetch()} />;

  function basculer(r: Role) {
    setOuverts((avant) => {
      const apres = new Set(avant);
      if (!apres.delete(r)) apres.add(r);
      return apres;
    });
  }

  return (
    <>
      <div className="mb-5">
        <Segmented
          label="Affichage"
          valeur={vue}
          onChange={setVue}
          options={[
            { valeur: 'liste', label: 'Tous les grades' },
            { valeur: 'comparer', label: 'Comparer deux grades' },
          ]}
        />
      </div>
      {vue === 'comparer' ? (
        <ComparerGrades grades={grades} paire={paire} onPaire={setPaire} />
      ) : (
        <div className="flex flex-col gap-7">
          {FAMILLES_GRADES.map((f) => {
            const siens = grades.filter((g) => g.famille === f.code);
            if (siens.length === 0) return null;
            return (
              <section key={f.code} aria-label={f.label}>
                <SectionTitre>{f.label}</SectionTitre>
                <div className="card overflow-hidden">
                  {siens.map((g) => (
                    <LigneGrade
                      key={g.code}
                      grade={g}
                      moi={moi?.role === g.code}
                      membres={(membres ?? []).filter((m) => m.role === g.code)}
                      ouvert={ouverts.has(g.code)}
                      onBasculer={() => basculer(g.code)}
                      onComparer={() => {
                        setPaire([g.code, g.code === 'MODERATOR' ? 'HELPER' : 'MODERATOR']);
                        setVue('comparer');
                      }}
                    />
                  ))}
                </div>
              </section>
            );
          })}
        </div>
      )}
    </>
  );
}

function LigneGrade({
  grade,
  moi,
  membres,
  ouvert,
  onBasculer,
  onComparer,
}: {
  grade: GradeEquipe;
  moi: boolean;
  membres: MembreEquipe[];
  ouvert: boolean;
  onBasculer: () => void;
  onComparer: () => void;
}) {
  const { peut } = useDroits();
  const id = `grade-${grade.code}`;
  return (
    <div className="border-b border-line last:border-0">
      <button
        type="button"
        aria-expanded={ouvert}
        aria-controls={id}
        onClick={onBasculer}
        className="grid w-full grid-cols-[minmax(0,1fr)_auto_auto] items-center gap-x-4 gap-y-2 px-4 py-3.5 text-left hover:bg-surface-2 focus-visible:-outline-offset-2 md:grid-cols-[176px_minmax(0,1fr)_auto_auto] md:px-5"
      >
        <span className="flex items-center gap-2">
          <GradeBadge role={grade.code} />
          {moi && <span className="text-[13px] text-fg-3">toi</span>}
        </span>
        <span className="col-span-3 text-fg-2 max-md:order-last md:col-span-1">{METIER_GRADES[grade.code]}</span>
        <span className="tabular text-[13px] text-fg-3">
          {grade.membres === 0 ? 'Aucun membre' : pluriel(grade.membres, 'membre')}
        </span>
        <Icone nom={ouvert ? 'chevron-down' : 'chevron-right'} taille={16} className="text-fg-3" />
      </button>
      {ouvert && (
        <div id={id} className="px-4 pb-5 pt-1 md:px-5">
          <div className="grid gap-x-8 gap-y-5 md:grid-cols-2 xl:grid-cols-3">
            {parTheme(resumer(accesDe(grade))).map((t) => (
              <div key={t.code} className="min-w-0">
                <h3 className="mb-1.5 text-[13px] font-medium text-fg-3">{t.label}</h3>
                <ul className="flex flex-col gap-1.5 leading-5 text-fg">
                  {t.acces.map((a) => (
                    <li key={a.code} className="flex gap-2">
                      <Icone nom="check" taille={14} className="mt-[3px] flex-none text-success" />
                      <span className="min-w-0">{a.texte}</span>
                    </li>
                  ))}
                </ul>
              </div>
            ))}
          </div>
          <div className="mt-5 flex flex-wrap items-center gap-x-4 gap-y-3">
            <Mot onClick={onComparer}>Comparer</Mot>
            {membres.map((m) => {
              const visage = (
                <>
                  <MCAvatar uuid={m.minecraftUuid} size={22} />
                  {m.minecraftUsername}
                </>
              );
              return peut('joueurs.voir') ? (
                <Link key={m.id} href={`/players/${m.id}`} className="lien-discret flex min-h-8 items-center gap-2 text-fg-2 hover:text-fg">
                  {visage}
                </Link>
              ) : (
                <span key={m.id} className="flex items-center gap-2 text-fg-2">
                  {visage}
                </span>
              );
            })}
          </div>
        </div>
      )}
    </div>
  );
}
