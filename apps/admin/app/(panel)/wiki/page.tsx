'use client';

import { keepPreviousData, useQuery } from '@tanstack/react-query';
import dynamic from 'next/dynamic';
import { Suspense, useState } from 'react';
import { Garde } from '@/components/Garde';
import { useRecherche } from '@/components/contenu/recherche';
import { useVue } from '@/components/contenu/vue';
import { useAdresse } from '@/components/listes/adresse';
import { OngletsListe } from '@/components/listes/OngletsListe';
import { Button, Mot } from '@/components/ui/Button';
import { DataTable, type Colonne } from '@/components/ui/DataTable';
import { InputRecherche } from '@/components/ui/Field';
import { Icone } from '@/components/ui/Icone';
import { PageHeader } from '@/components/ui/PageHeader';
import { Chargement, EmptyState } from '@/components/ui/States';
import {
  ChoixEtiquettes,
  Etiquette,
  StatutArticle,
  STATUTS,
  STATUTS_ORDRE,
  trier,
} from '@/components/wiki/commun';
import s from '@/components/wiki/wiki.module.css';
import { dateHeure, dateJour } from '@/lib/format';
import type { WikiEntry, WikiEntryStatus } from '@/lib/types';
import { listEntries, listTags } from '@/lib/wiki';

const chargement = () => (
  <div className="page">
    <div className="card p-5">
      <Chargement lignes={6} />
    </div>
  </div>
);
// Le moteur Markdown ne se charge qu'à l'ouverture d'un article.
const Article = dynamic(() => import('@/components/wiki/Article'), {
  ssr: false,
  loading: chargement,
});
const Redaction = dynamic(() => import('@/components/wiki/Redaction').then((m) => m.Redaction), {
  ssr: false,
  loading: chargement,
});

const NOUVEAU = 'nouveau';

export default function PageWiki() {
  return (
    <Garde capacites={['wiki.editer']}>
      <Suspense>
        <Wiki />
      </Suspense>
    </Garde>
  );
}

/** Liste, article ou rédaction : c'est l'adresse qui le dit (?entree=<id>, aussi depuis Ctrl K). */
function Wiki() {
  const { lire, aller } = useVue();
  const entree = lire('entree');
  const ouvrir = (id: string | null) => aller({ entree: id });
  if (entree === NOUVEAU) return <Redaction onFini={(id) => ouvrir(id ?? null)} />;
  if (entree) return <Article key={entree} id={entree} onRetour={() => ouvrir(null)} />;
  return <Liste onOuvrir={ouvrir} />;
}

const COLONNES: Colonne<WikiEntry>[] = [
  {
    cle: 'titre',
    titre: 'Article',
    principal: true,
    souple: true,
    rendu: (e) => (
      <span className="two block min-w-0">
        <span className="block truncate">{e.title}</span>
        {e.summary && <span className="sub2 truncate font-normal">{e.summary}</span>}
      </span>
    ),
  },
  {
    cle: 'etiquettes',
    titre: 'Étiquettes',
    cacherEtroit: true,
    serre: true,
    rendu: (e) => (
      <span className="flex items-center gap-1.5">
        {trier(e.tags)
          .slice(0, 3)
          .map((t) => (
            <Etiquette key={t.id} tag={t} />
          ))}
        {e.tags.length > 3 && (
          <span
            className="text-[13px] text-fg-3"
            title={trier(e.tags)
              .slice(3)
              .map((t) => t.label)
              .join(', ')}
          >
            +{e.tags.length - 3}
          </span>
        )}
      </span>
    ),
  },
  {
    cle: 'statut',
    titre: 'Statut',
    serre: true,
    rendu: (e) => <StatutArticle statut={e.status} />,
  },
  {
    cle: 'maj',
    titre: 'Modifié',
    serre: true,
    rendu: (e) => <span title={dateHeure(e.updatedAt)}>{dateJour(e.updatedAt)}</span>,
  },
];

function Liste({ onOuvrir }: { onOuvrir: (id: string) => void }) {
  const { lire, ecrire } = useAdresse();
  const { texte, setTexte, q } = useRecherche();
  const [filtre, setFiltre] = useState(false);
  const statut = STATUTS_ORDRE.find((x) => x === lire('statut'));
  const choisies = lire('etiquettes')?.split(',') ?? [];
  const choisir = (l: string[]) => ecrire({ etiquettes: l.join(',') || null });

  const tags =
    useQuery({ queryKey: ['wiki', 'tags'], queryFn: listTags, staleTime: 5 * 60_000 }).data ?? [];
  const articles = useQuery({
    queryKey: ['wiki', 'entries', q, statut, choisies],
    queryFn: () => listEntries({ q, status: statut, tags: choisies }),
    placeholderData: keepPreviousData,
  });
  const filtree = !!q || !!statut || choisies.length > 0;

  return (
    <div className="page">
      <PageHeader
        titre="Wiki"
        sousTitre="Lore, règles et mécaniques"
        actions={
          <Button variante="primary" icone="plus" onClick={() => onOuvrir(NOUVEAU)}>
            Nouvel article
          </Button>
        }
      />
      <div className="mb-4 flex flex-wrap items-center gap-3">
        <OngletsListe<WikiEntryStatus | 'TOUS'>
          label="Statut"
          classeEtroit="flex-1"
          valeur={statut ?? 'TOUS'}
          onChange={(v) => ecrire({ statut: v === 'TOUS' ? null : v })}
          options={[
            { valeur: 'TOUS', label: 'Tous' },
            ...STATUTS_ORDRE.map((v) => ({ valeur: v, label: STATUTS[v].pluriel })),
          ]}
        />
        {tags.length > 0 && (
          <Button aria-expanded={filtre} onClick={() => setFiltre(!filtre)}>
            Étiquettes
            {choisies.length > 0 && <span className="compteur">{choisies.length}</span>}
            <Icone nom="chevron-down" taille={14} className={filtre ? 'rotate-180' : undefined} />
          </Button>
        )}
        <InputRecherche
          raccourci="/"
          conteneur="w-full md:ml-auto md:w-[280px]"
          placeholder="Titre, résumé, contenu"
          aria-label="Rechercher dans le wiki"
          value={texte}
          onChange={(e) => setTexte(e.target.value)}
        />
      </div>
      {filtre ? (
        <div className={`card ${s.filtre}`}>
          <ChoixEtiquettes tags={tags} choisies={choisies} onChange={choisir} />
          {choisies.length > 0 && (
            <Mot className="justify-self-start" onClick={() => choisir([])}>
              Tout retirer
            </Mot>
          )}
        </div>
      ) : (
        choisies.length > 0 && (
          <div className="mb-4 flex flex-wrap gap-2">
            {tags
              .filter((t) => choisies.includes(t.slug))
              .map((t) => (
                <button
                  key={t.id}
                  type="button"
                  className="chip"
                  aria-pressed
                  aria-label={`Retirer ${t.label}`}
                  onClick={() => choisir(choisies.filter((x) => x !== t.slug))}
                >
                  {t.label}
                  <Icone nom="x" taille={14} />
                </button>
              ))}
          </div>
        )
      )}
      <DataTable
        label="Articles du wiki"
        colonnes={COLONNES}
        lignes={articles.data}
        cle={(e) => e.id}
        onOuvrir={(e) => onOuvrir(e.id)}
        chargement={articles.isLoading}
        erreur={articles.error}
        onReessayer={() => void articles.refetch()}
        vide={
          <EmptyState
            icone="book-open"
            titre={filtree ? 'Aucun article ne correspond.' : 'Aucun article pour le moment.'}
            action={
              !filtree && (
                <Button icone="plus" onClick={() => onOuvrir(NOUVEAU)}>
                  Écrire le premier article
                </Button>
              )
            }
          />
        }
      />
    </div>
  );
}
