import { familleGrade, libelleGrade } from '@/lib/libelles';

/**
 * Pastille de grade : une teinte par famille (direction, modération,
 * animation, création, technique, essai ; couleurs dans globals.css). Un
 * joueur ou un grade inconnu reste neutre. Le mot porte l'information, la
 * couleur ne fait que la doubler.
 */
export function GradeBadge({ role }: { role: string | null | undefined }) {
  return (
    <span className="grade" data-famille={familleGrade(role) ?? undefined}>
      {libelleGrade(role)}
    </span>
  );
}
