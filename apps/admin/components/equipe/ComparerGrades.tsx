'use client';

import { Fragment, useState } from 'react';
import { Interrupteur, Select } from '@/components/ui/Field';
import { GradeBadge } from '@/components/ui/GradeBadge';
import { Icone } from '@/components/ui/Icone';
import { EmptyState } from '@/components/ui/States';
import { LIBELLES_GRADES } from '@/lib/libelles';
import type { GradeEquipe, Role } from '@/lib/types';
import { OptionsGrades } from './OptionsGrades';
import { METIER_GRADES, lignesComparees, parTheme } from './acces';

/** Deux grades côte à côte : une ligne par accès, une coche par grade qui l'a. */
export function ComparerGrades({
  grades,
  paire,
  onPaire,
}: {
  grades: GradeEquipe[];
  paire: [Role, Role];
  onPaire: (p: [Role, Role]) => void;
}) {
  const [ecarts, setEcarts] = useState(true);
  const codes = grades.map((g) => g.code);
  const [a, b] = paire;
  const toutes = lignesComparees(
    grades.find((g) => g.code === a),
    grades.find((g) => g.code === b),
  );
  const themes = parTheme(ecarts ? toutes.filter((l) => l.a !== l.b) : toutes);

  return (
    <>
      <div className="mb-4 flex flex-wrap items-center gap-3">
        {([0, 1] as const).map((i) => (
          <Fragment key={i}>
            {i === 1 && <span className="text-fg-3 max-sm:hidden">et</span>}
            <Select
              aria-label={i === 0 ? 'Premier grade' : 'Deuxième grade'}
              className="w-full sm:w-52"
              value={paire[i]}
              onChange={(e) => {
                const r = e.target.value as Role;
                onPaire(i === 0 ? [r, b] : [a, r]);
              }}
            >
              <OptionsGrades grades={codes} />
            </Select>
          </Fragment>
        ))}
        <span className="flex min-h-9 items-center gap-2.5 text-fg-2 sm:ml-auto">
          <Interrupteur actif={ecarts} onChange={setEcarts} label="Différences seulement" />
          Différences seulement
        </span>
      </div>
      <div className="dt-wrap">
        <table className="dt">
          <caption className="sr-only">
            Accès des grades {LIBELLES_GRADES[a]} et {LIBELLES_GRADES[b]}
          </caption>
          <thead>
            <tr>
              <th scope="col">Accès</th>
              {paire.map((r, i) => (
                <th key={i} scope="col" className="w-px max-sm:!px-2" title={METIER_GRADES[r]}>
                  <GradeBadge role={r} />
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {themes.length === 0 && (
              <tr>
                <td colSpan={3}>
                  <EmptyState icone="circle-check" titre="Ces deux grades ont les mêmes accès." />
                </td>
              </tr>
            )}
            {themes.map((t) => (
              <Fragment key={t.code}>
                <tr className="grp">
                  <td colSpan={3}>{t.label}</td>
                </tr>
                {t.acces.map((l) => (
                  <tr key={l.code}>
                    <td className="!text-fg">{l.texte}</td>
                    {[l.a, l.b].map((oui, i) => (
                      <td key={i} className="max-sm:!px-2">
                        <span className="flex justify-center">
                          <Icone
                            nom={oui ? 'check' : 'minus'}
                            taille={16}
                            label={oui ? 'Oui' : 'Non'}
                            className={oui ? 'text-success' : 'text-fg-3'}
                          />
                        </span>
                      </td>
                    ))}
                  </tr>
                ))}
              </Fragment>
            ))}
          </tbody>
        </table>
      </div>
    </>
  );
}
