'use client';

import { useQuery } from '@tanstack/react-query';
import Link from 'next/link';
import { Card } from '@/components/ui/Card';
import { Chargement } from '@/components/ui/States';
import { dateHeure, ilYa } from '@/lib/format';
import { listEntries, listIdeas } from '@/lib/wiki';

interface Ligne {
  id: string;
  titre: string;
  quand: string;
  href: string;
}

/** Accueil d'un grade sans file : ce que l'équipe a écrit en dernier. */
export function Nouveautes() {
  const idees = useQuery({ queryKey: ['wiki', 'ideas'], queryFn: () => listIdeas() });
  const articles = useQuery({ queryKey: ['wiki', 'entries', 'recents'], queryFn: () => listEntries() });
  return (
    <div className="grid gap-4 lg:grid-cols-2">
      <Liste
        titre="Dernières idées"
        tout="/wiki/ideas"
        vide="Aucune idée pour le moment."
        lignes={idees.data?.map((i) => ({
          id: i.id,
          titre: i.title,
          quand: i.createdAt,
          href: `/wiki/ideas?idee=${encodeURIComponent(i.id)}`,
        }))}
        erreur={!!idees.error}
      />
      <Liste
        titre="Articles modifiés"
        tout="/wiki"
        vide="Aucun article pour le moment."
        lignes={articles.data?.map((a) => ({
          id: a.id,
          titre: a.title,
          quand: a.updatedAt,
          href: `/wiki?entree=${encodeURIComponent(a.id)}`,
        }))}
        erreur={!!articles.error}
      />
    </div>
  );
}

function Liste({
  titre,
  tout,
  vide,
  lignes,
  erreur,
}: {
  titre: string;
  tout: string;
  vide: string;
  lignes?: Ligne[];
  erreur: boolean;
}) {
  if (erreur && !lignes) return null;
  const recentes = lignes && [...lignes].sort((a, b) => b.quand.localeCompare(a.quand)).slice(0, 5);
  return (
    <Card
      titre={titre}
      meta={
        <Link href={tout} className="lien">
          Tout voir
        </Link>
      }
    >
      {!recentes ? (
        <Chargement lignes={5} />
      ) : recentes.length === 0 ? (
        <p className="text-[14px] text-fg-3">{vide}</p>
      ) : (
        <ul className="-my-2 divide-y divide-line">
          {recentes.map((l) => (
            <li key={l.id}>
              <Link href={l.href} className="flex min-h-11 items-center gap-4 py-2 text-fg lien-discret">
                <span className="min-w-0 flex-1 truncate font-medium">{l.titre}</span>
                <span className="flex-none text-[13px] text-fg-3" title={dateHeure(l.quand)}>
                  {ilYa(l.quand)}
                </span>
              </Link>
            </li>
          ))}
        </ul>
      )}
    </Card>
  );
}
