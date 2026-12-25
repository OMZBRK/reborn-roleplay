import { LIBELLES_GRADES } from '@/lib/libelles';
import type { Role } from '@/lib/types';
import { gradesParFamille } from './donnees';

/** Options d'une liste déroulante de grades, rangées par famille. */
export function OptionsGrades({ grades }: { grades?: readonly Role[] }) {
  return (
    <>
      {gradesParFamille(grades).map((f) => (
        <optgroup key={f.code} label={f.label}>
          {f.grades.map((r) => (
            <option key={r} value={r}>
              {LIBELLES_GRADES[r]}
            </option>
          ))}
        </optgroup>
      ))}
    </>
  );
}
