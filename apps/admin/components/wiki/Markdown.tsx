'use client';

import { memo } from 'react';
import ReactMarkdown, { type Components } from 'react-markdown';
import remarkGfm from 'remark-gfm';

export interface Titre {
  /** Ligne du titre dans le texte source : elle relie le sommaire à la page. */
  ligne: number;
  niveau: 2 | 3;
  texte: string;
  ancre: string;
}

const sansStyle = (t: string) =>
  t
    .replace(/`([^`]+)`/g, '$1')
    .replace(/(\*\*|__)(.+?)\1/g, '$2')
    .replace(/\*([^*]+)\*/g, '$1')
    .replace(/\[([^\]]+)\]\([^)]*\)/g, '$1')
    .trim();

const enAncre = (t: string) =>
  t
    .toLowerCase()
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '') || 'section';

/** Titres « ## » et « ### » d'un article, hors blocs de code, avec des ancres uniques. */
export function lireTitres(corps: string): Titre[] {
  const vus = new Map<string, number>();
  const titres: Titre[] = [];
  let code = false;
  corps.split('\n').forEach((brute, i) => {
    const l = brute.trim();
    if (/^(```|~~~)/.test(l)) {
      code = !code;
      return;
    }
    const m = code ? null : /^(#{2,3})\s+(.+?)\s*#*$/.exec(l);
    if (!m) return;
    const texte = sansStyle(m[2]!);
    const base = enAncre(texte);
    const n = vus.get(base) ?? 0;
    vus.set(base, n + 1);
    titres.push({
      ligne: i + 1,
      niveau: m[1]!.length as 2 | 3,
      texte,
      ancre: n ? `${base}-${n}` : base,
    });
  });
  return titres;
}

/** Texte d'un article. Aucun HTML brut : react-markdown l'ignore. */
export const Markdown = memo(function Markdown({ corps }: { corps: string }) {
  const ancres = new Map(lireTitres(corps).map((t) => [t.ligne, t.ancre]));
  const composants: Components = {
    h2: ({ node, ...p }) => <h2 id={ancres.get(node?.position?.start.line ?? 0)} {...p} />,
    h3: ({ node, ...p }) => <h3 id={ancres.get(node?.position?.start.line ?? 0)} {...p} />,
    table: ({ node: _node, ...p }) => (
      <div className="wiki-table-wrap">
        <table {...p} />
      </div>
    ),
  };
  return (
    <div className="wiki-prose">
      <ReactMarkdown remarkPlugins={[remarkGfm]} components={composants}>
        {corps}
      </ReactMarkdown>
    </div>
  );
});
