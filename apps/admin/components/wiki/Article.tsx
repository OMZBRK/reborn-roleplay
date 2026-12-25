'use client';

import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { Button } from '@/components/ui/Button';
import { LienRetour, PageHeader } from '@/components/ui/PageHeader';
import { Chargement, EmptyState, ErrorState } from '@/components/ui/States';
import { ApiError } from '@/lib/api';
import { defilement } from '@/lib/defilement';
import { dateJour, pluriel } from '@/lib/format';
import { getEntry } from '@/lib/wiki';
import { Etiquette, StatutArticle, trier } from './commun';
import { lireTitres, Markdown, type Titre } from './Markdown';
import { Redaction } from './Redaction';
import s from './wiki.module.css';

/** Un article : lecture, puis rédaction à la même adresse. */
export default function Article({ id, onRetour }: { id: string; onRetour: () => void }) {
  const [redaction, setRedaction] = useState(false);
  const {
    data: a,
    error,
    refetch,
  } = useQuery({ queryKey: ['wiki', 'entry', id], queryFn: () => getEntry(id) });
  const retour = <LienRetour onClick={onRetour}>Wiki</LienRetour>;

  if (!a) {
    return (
      <div className="page">
        <PageHeader titre="Article" retour={retour} />
        {error instanceof ApiError && error.status === 404 ? (
          <EmptyState
            icone="search"
            titre="Article introuvable."
            aide="Il a été supprimé, ou l’adresse est incomplète."
            action={<Button onClick={onRetour}>Retour à la liste</Button>}
          />
        ) : error ? (
          <ErrorState erreur={error} onReessayer={() => void refetch()} />
        ) : (
          <div className="card p-5">
            <Chargement lignes={6} />
          </div>
        )}
      </div>
    );
  }
  if (redaction)
    return <Redaction article={a} onFini={() => setRedaction(false)} onSupprime={onRetour} />;

  const titres = lireTitres(a.body);
  return (
    <div className="page">
      <PageHeader
        retour={retour}
        titre={a.title}
        apresTitre={<StatutArticle statut={a.status} />}
        sousTitre={
          <>
            Modifié le {dateJour(a.updatedAt)}
            {a._count && ` · ${pluriel(a._count.revisions, 'révision')}`}
          </>
        }
        actions={
          <Button icone="pencil" onClick={() => setRedaction(true)}>
            Modifier
          </Button>
        }
      />
      <div className={s.lecture}>
        <article className="min-w-0">
          {(a.summary || a.tags.length > 0) && (
            <div className={s.chapeau}>
              {a.summary && <p>{a.summary}</p>}
              {a.tags.length > 0 && (
                <div className="flex flex-wrap gap-1.5">
                  {trier(a.tags).map((t) => (
                    <Etiquette key={t.id} tag={t} />
                  ))}
                </div>
              )}
            </div>
          )}
          {titres.length > 1 && (
            <details className={s.sommaireEtroit}>
              <summary>Sommaire</summary>
              <Sommaire titres={titres} />
            </details>
          )}
          <Markdown corps={a.body} />
          {a.sources && (
            <p className={s.sources}>
              <b>Sources</b> {a.sources}
            </p>
          )}
        </article>
        {titres.length > 1 && (
          <aside className={s.sommaire}>
            <b>Sur cette page</b>
            <Sommaire titres={titres} />
          </aside>
        )}
      </div>
    </div>
  );
}

const Sommaire = ({ titres }: { titres: Titre[] }) => (
  <nav aria-label="Sommaire">
    {titres.map((t) => (
      <button
        key={t.ancre}
        type="button"
        data-niveau={t.niveau}
        onClick={() => document.getElementById(t.ancre)?.scrollIntoView({ behavior: defilement() })}
      >
        {t.texte}
      </button>
    ))}
  </nav>
);
