import { GradeBadge } from '@/components/ui/GradeBadge';
import { Icone } from '@/components/ui/Icone';
import type { GradeEquipe, Role } from '@/lib/types';
import { METIER_GRADES, comparer, type Acces } from './acces';

/** Fenêtre « Changer de grade » : le métier du nouveau grade, ce qu'il ouvre et ce qu'il ferme. */
export function EffetGrade({ de, vers, grades }: { de: Role; vers: Role; grades: GradeEquipe[] | undefined }) {
  const effet = grades
    ? comparer(
        grades.find((g) => g.code === de),
        grades.find((g) => g.code === vers),
      )
    : null;
  return (
    <div className="rounded-[8px] bg-surface-2 px-4 py-3.5" aria-live="polite">
      <div className="flex flex-wrap items-center gap-x-2 gap-y-1.5">
        <GradeBadge role={de} />
        <Icone nom="chevron-right" taille={14} className="text-fg-3" />
        <GradeBadge role={vers} />
        <span className="min-w-0 basis-full text-fg-2 md:ml-1 md:basis-0 md:grow">{METIER_GRADES[vers]}</span>
      </div>
      {effet && (
        <div className={`mt-3.5 grid gap-x-6 gap-y-4 ${effet.ouvre.length > 0 && effet.ferme.length > 0 ? 'md:grid-cols-2' : ''}`}>
          <Liste titre="Ouvre" acces={effet.ouvre} seule={effet.ferme.length === 0} />
          <Liste titre="Ferme" acces={effet.ferme} seule={effet.ouvre.length === 0} />
          {effet.ouvre.length + effet.ferme.length === 0 && (
            <p className="text-[13px] text-fg-3">Aucun accès au panel ne change.</p>
          )}
        </div>
      )}
    </div>
  );
}

function Liste({ titre, acces, seule }: { titre: 'Ouvre' | 'Ferme'; acces: Acces[]; seule: boolean }) {
  if (acces.length === 0) return null;
  const ouvre = titre === 'Ouvre';
  return (
    <div className="min-w-0">
      <h3 className={`mb-1.5 text-[13px] font-semibold ${ouvre ? 'text-success' : 'text-danger-text'}`}>
        {titre} {acces.length} accès
      </h3>
      <ul className={`grid gap-x-6 gap-y-1 text-[13px] leading-5 text-fg ${seule ? 'md:grid-cols-2' : ''}`}>
        {acces.map((a) => (
          <li key={a.code} className="flex gap-2">
            <Icone
              nom={ouvre ? 'plus' : 'minus'}
              taille={14}
              className={`mt-[3px] flex-none ${ouvre ? 'text-success' : 'text-danger-text'}`}
            />
            <span className="min-w-0">{a.texte}</span>
          </li>
        ))}
      </ul>
    </div>
  );
}
