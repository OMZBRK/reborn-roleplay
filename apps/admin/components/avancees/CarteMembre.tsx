import { MCAvatar } from '@/components/MCAvatar';
import { Badge } from '@/components/ui/Badge';
import { GradeBadge } from '@/components/ui/GradeBadge';
import { dateHeure } from '@/lib/format';
import { anciennete, type Membre } from './types';
import { Vignettes, type Ouvrir } from './Vignettes';

/** Un membre : sur quoi il travaille, depuis quand, et ce qu'il a montré. */
export function CarteMembre({
  membre: m,
  maintenant,
  onOuvrir,
  onTout,
}: {
  membre: Membre;
  maintenant: number;
  onOuvrir: Ouvrir;
  onTout: (m: Membre) => void;
}) {
  return (
    <li className="card flex flex-col gap-3 px-4 py-4">
      <div className="flex items-center gap-2.5">
        <MCAvatar uuid={m.uuid ?? m.pseudo} size={28} />
        <h3 className="min-w-0 truncate font-semibold text-fg">{m.pseudo}</h3>
        <GradeBadge role={m.grade} />
      </div>
      <div className="flex flex-col gap-1">
        <p className={`[overflow-wrap:anywhere] ${m.texte ? 'text-fg' : 'text-fg-3'}`}>{m.texte || 'Rien en cours.'}</p>
        <Anciennete depuis={m.depuis} maintenant={maintenant} />
      </div>
      {m.realisations.length > 0 && (
        <div className="flex flex-col gap-2">
          <Vignettes membre={m} onOuvrir={onOuvrir} onTout={onTout} />
        </div>
      )}
    </li>
  );
}

/** « depuis 3 j », et au bout de deux semaines « à mettre à jour ». */
export function Anciennete({ depuis, maintenant }: { depuis: string | null; maintenant: number }) {
  if (!depuis) return null;
  const { texte, vieux } = anciennete(depuis, maintenant);
  return (
    <div className="help flex flex-wrap items-center gap-x-3">
      <span title={dateHeure(depuis)}>{texte}</span>
      {vieux && <Badge ton="attention">à mettre à jour</Badge>}
    </div>
  );
}
