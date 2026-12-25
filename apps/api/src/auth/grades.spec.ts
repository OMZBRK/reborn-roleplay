import { readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { GRADES_STAFF, presenterGrade } from './grades';

/** Copie de la table lue par le mode démo du panel, qui ne peut pas importer l'API. */
const FICHIER_DEMO = join(__dirname, '../../../admin/dev/demo/grades.json');

describe('grades — copie du mode démo du panel', () => {
  // Après un changement de la table : MAJ_DEMO=1 pnpm exec jest src/auth/grades.spec.ts
  it('la démo montre exactement les accès de l’API', () => {
    const attendu = GRADES_STAFF.map((g) => presenterGrade(g, 0));
    if (process.env.MAJ_DEMO) {
      writeFileSync(FICHIER_DEMO, `${JSON.stringify(attendu, null, 2)}\n`);
    }
    expect(JSON.parse(readFileSync(FICHIER_DEMO, 'utf-8'))).toEqual(attendu);
  });
});
