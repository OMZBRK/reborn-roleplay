import { Badge } from '@/components/ui/Badge';
import type { TonBadge } from '@/lib/statuts';
import type { WikiEntryStatus, WikiTag, WikiTagKind } from '@/lib/types';
import s from './wiki.module.css';

export const STATUTS: Record<WikiEntryStatus, { nom: string; pluriel: string; ton: TonBadge }> = {
  PUBLISHED: { nom: 'Publié', pluriel: 'Publiés', ton: 'succes' },
  DRAFT: { nom: 'Brouillon', pluriel: 'Brouillons', ton: 'attention' },
  ARCHIVED: { nom: 'Archivé', pluriel: 'Archivés', ton: 'neutre' },
};
export const STATUTS_ORDRE = Object.keys(STATUTS) as WikiEntryStatus[];

export const FAMILLES: Record<WikiTagKind, string> = {
  SOURCE: 'Source',
  CANON: 'Canonicité',
  TYPE: 'Type',
  AUDIENCE: 'Audience',
};
const ORDRE = Object.keys(FAMILLES) as WikiTagKind[];

export const trier = (tags: WikiTag[]) => ORDRE.flatMap((k) => tags.filter((t) => t.kind === k));

export const StatutArticle = ({ statut }: { statut: WikiEntryStatus }) => (
  <Badge ton={STATUTS[statut].ton}>{STATUTS[statut].nom}</Badge>
);

/** La couleur vient de la base : seul un vrai code couleur est posé dans la page. */
const Pastille = ({ couleur }: { couleur: string | null }) =>
  couleur && /^#[0-9a-f]{3,8}$/i.test(couleur) ? (
    <span className="badge-dot" style={{ background: couleur }} aria-hidden />
  ) : null;

export const Etiquette = ({ tag }: { tag: WikiTag }) => (
  <span className="tag gap-1.5" title={FAMILLES[tag.kind]}>
    <Pastille couleur={tag.color} />
    {tag.label}
  </span>
);

/** Étiquettes à cocher, rangées par famille (filtre de la liste, rédaction). */
export function ChoixEtiquettes({
  tags,
  choisies,
  onChange,
}: {
  tags: WikiTag[];
  choisies: string[];
  onChange: (slugs: string[]) => void;
}) {
  return (
    <div className={s.familles}>
      {ORDRE.map((k) => {
        const siens = tags.filter((t) => t.kind === k);
        if (siens.length === 0) return null;
        return (
          <div key={k} className={s.famille} role="group" aria-label={FAMILLES[k]}>
            <span>{FAMILLES[k]}</span>
            <div>
              {siens.map((t) => {
                const actif = choisies.includes(t.slug);
                return (
                  <button
                    key={t.id}
                    type="button"
                    className="chip"
                    aria-pressed={actif}
                    onClick={() =>
                      onChange(actif ? choisies.filter((x) => x !== t.slug) : [...choisies, t.slug])
                    }
                  >
                    <Pastille couleur={t.color} />
                    {t.label}
                  </button>
                );
              })}
            </div>
          </div>
        );
      })}
    </div>
  );
}
