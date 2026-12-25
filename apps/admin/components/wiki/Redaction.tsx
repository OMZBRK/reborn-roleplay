'use client';

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useRef, useState } from 'react';
import { toast } from 'sonner';
import { Dessin } from '@/components/contenu/Dessin';
import { useGardeSortie } from '@/components/contenu/garde-sortie';
import { Button } from '@/components/ui/Button';
import { Card } from '@/components/ui/Card';
import { useConfirm } from '@/components/ui/Dialog';
import { Field, Input, Select, Textarea } from '@/components/ui/Field';
import { LienRetour, PageHeader } from '@/components/ui/PageHeader';
import { messageErreur } from '@/components/ui/States';
import { Segmented } from '@/components/ui/Tabs';
import { useDroits } from '@/lib/droits';
import { dateHeure } from '@/lib/format';
import { useRaccourcis } from '@/lib/raccourcis';
import type { WikiEntry, WikiEntryStatus } from '@/lib/types';
import { createEntry, deleteEntry, listTags, updateEntry } from '@/lib/wiki';
import { ChoixEtiquettes, STATUTS } from './commun';
import { Markdown } from './Markdown';
import s from './wiki.module.css';

/** Mise en forme : entoure le passage choisi, ou commence chacune de ses lignes. */
const OUTILS = [
  { nom: 'titre', label: 'Titre', ligne: '## ' },
  { nom: 'gras', label: 'Gras', entoure: ['**', '**'], touche: 'b' },
  { nom: 'italique', label: 'Italique', entoure: ['*', '*'], touche: 'i' },
  { nom: 'liste', label: 'Liste', ligne: '- ' },
  { nom: 'citation', label: 'Citation', ligne: '> ' },
  { nom: 'lien', label: 'Lien', entoure: ['[', '](https://)'] },
] as const;

function mettreEnForme(zone: HTMLTextAreaElement, o: (typeof OUTILS)[number]) {
  const { value, selectionStart: a, selectionEnd: b } = zone;
  zone.focus();
  // `insertText` garde l'annulation du navigateur (Ctrl Z).
  if ('ligne' in o) {
    const debut = value.lastIndexOf('\n', a - 1) + 1;
    zone.setSelectionRange(debut, b);
    const lignes = value.slice(debut, b).split('\n');
    document.execCommand('insertText', false, lignes.map((l) => o.ligne + l).join('\n'));
  } else {
    const [avant, apres] = o.entoure;
    document.execCommand('insertText', false, avant + value.slice(a, b) + apres);
    if (a === b) zone.setSelectionRange(a + avant.length, a + avant.length);
  }
}

/** Écrire ou corriger un article. `article` absent : un nouveau. */
export function Redaction({
  article,
  onFini,
  onSupprime,
}: {
  article?: WikiEntry;
  /** Fermé ou enregistré ; `id` : l'article créé. */
  onFini: (id?: string) => void;
  onSupprime?: () => void;
}) {
  const qc = useQueryClient();
  const { peut } = useDroits();
  const { confirmer } = useConfirm();
  const zone = useRef<HTMLTextAreaElement>(null);
  const [f, setF] = useState({
    title: article?.title ?? '',
    summary: article?.summary ?? '',
    body: article?.body ?? '',
    sources: article?.sources ?? '',
    status: article?.status ?? ('DRAFT' as WikiEntryStatus),
    tagSlugs: article?.tags.map((t) => t.slug) ?? [],
  });
  const [sale, setSale] = useState(false);
  const [apercu, setApercu] = useState(false);
  const quitter = useGardeSortie(sale);
  const tags = useQuery({ queryKey: ['wiki', 'tags'], queryFn: listTags });
  const poser = (p: Partial<typeof f>) => {
    setF((x) => ({ ...x, ...p }));
    setSale(true);
  };
  const complet = f.title.trim() !== '' && f.body.trim() !== '';

  const enregistrer = useMutation({
    mutationFn: () => {
      const corps = {
        ...f,
        title: f.title.trim(),
        summary: f.summary.trim(),
        sources: f.sources.trim(),
      };
      return article ? updateEntry(article.id, corps) : createEntry(corps);
    },
    onSuccess: async (e) => {
      toast.success(article ? 'Article enregistré' : 'Article créé');
      const relu = qc.invalidateQueries({ queryKey: ['wiki'] });
      if (article) await relu;
      // Avant `setSale` : l'adresse du nouvel article prend la place de l'étape de la garde.
      onFini(e.id);
      setSale(false);
    },
    onError: (e) =>
      toast.error('L’article n’est pas enregistré', { description: messageErreur(e) }),
  });
  const supprimer = useMutation({
    mutationFn: () => deleteEntry(article!.id),
    onSuccess: () => {
      setSale(false);
      toast.success('Article supprimé');
      void qc.invalidateQueries({ queryKey: ['wiki', 'entries'] });
      onSupprime?.();
    },
    onError: (e) => toast.error('Suppression impossible', { description: messageErreur(e) }),
  });
  async function demanderSuppression() {
    const ok = await confirmer({
      titre: `Supprimer « ${article!.title} » ?`,
      message: 'L’article et ses révisions sont supprimés définitivement.',
      confirmer: 'Supprimer',
      danger: true,
      retaper: article!.title,
    });
    if (ok) supprimer.mutate();
  }

  const sauver = () => complet && sale && !enregistrer.isPending && enregistrer.mutate();
  const fermer = async () => {
    if (await quitter()) onFini();
  };
  useRaccourcis([{ touche: 's', ctrl: true, action: (e) => (e.preventDefault(), sauver()) }]);

  return (
    <div className="page">
      <PageHeader
        retour={
          <LienRetour onClick={() => void fermer()}>{article ? article.title : 'Wiki'}</LienRetour>
        }
        titre={article ? 'Modifier l’article' : 'Nouvel article'}
        sousTitre={
          sale ? (
            <span className="text-warning">Non enregistré</span>
          ) : (
            article && `Enregistré le ${dateHeure(article.updatedAt)}`
          )
        }
        actions={
          <>
            {article && peut('wiki.supprimer') && (
              <Button
                variante="danger"
                enCours={supprimer.isPending}
                onClick={() => void demanderSuppression()}
              >
                Supprimer
              </Button>
            )}
            <Button variante="ghost" onClick={() => void fermer()}>
              Annuler
            </Button>
            <Button
              variante="primary"
              raccourci="Ctrl S"
              enCours={enregistrer.isPending}
              disabled={!complet || !sale}
              onClick={sauver}
            >
              Enregistrer
            </Button>
          </>
        }
      />
      <div className="split">
        <div className="stack">
          <Field label="Titre">
            {(id) => (
              <Input
                id={id}
                grand
                autoFocus={!article}
                maxLength={200}
                placeholder="Ex. : Sharingan, mécaniques et paliers"
                value={f.title}
                onChange={(e) => poser({ title: e.target.value })}
              />
            )}
          </Field>
          <Field label="Résumé (facultatif)">
            {(id) => (
              <Input
                id={id}
                maxLength={1000}
                placeholder="Une phrase, affichée dans la liste"
                value={f.summary}
                onChange={(e) => poser({ summary: e.target.value })}
              />
            )}
          </Field>
          <section className={`card ${s.texte}`} aria-label="Texte de l’article">
            <div className={s.barre}>
              <Segmented
                label="Affichage"
                valeur={apercu ? 'apercu' : 'ecrire'}
                onChange={(v) => setApercu(v === 'apercu')}
                options={[
                  { valeur: 'ecrire', label: 'Écrire' },
                  { valeur: 'apercu', label: 'Aperçu' },
                ]}
              />
              {!apercu && (
                <div className={s.outils} role="toolbar" aria-label="Mise en forme">
                  {OUTILS.map((o) => (
                    <button
                      key={o.nom}
                      type="button"
                      className="btn-icon"
                      aria-label={o.label}
                      title={
                        'touche' in o ? `${o.label} (Ctrl ${o.touche.toUpperCase()})` : o.label
                      }
                      onMouseDown={(e) => e.preventDefault()}
                      onClick={() => zone.current && mettreEnForme(zone.current, o)}
                    >
                      <Dessin nom={o.nom} />
                    </button>
                  ))}
                </div>
              )}
            </div>
            {apercu ? (
              <div className={s.apercu}>
                {f.body.trim() ? (
                  <Markdown corps={f.body} />
                ) : (
                  <p className="help">Rien à afficher.</p>
                )}
              </div>
            ) : (
              <Textarea
                ref={zone}
                aria-label="Texte de l’article"
                placeholder={'## Un titre\n\nLe texte, en Markdown.'}
                value={f.body}
                onChange={(e) => poser({ body: e.target.value })}
                onKeyDown={(e) => {
                  const o =
                    (e.ctrlKey || e.metaKey) &&
                    OUTILS.find((x) => 'touche' in x && x.touche === e.key.toLowerCase());
                  if (!o) return;
                  e.preventDefault();
                  mettreEnForme(e.currentTarget, o);
                }}
              />
            )}
          </section>
        </div>
        <div className="stack">
          <Card>
            <Field label="Statut">
              {(id) => (
                <Select
                  id={id}
                  value={f.status}
                  onChange={(e) => poser({ status: e.target.value as WikiEntryStatus })}
                >
                  {Object.entries(STATUTS).map(([k, x]) => (
                    <option key={k} value={k}>
                      {x.nom}
                    </option>
                  ))}
                </Select>
              )}
            </Field>
            {article?._count && (
              <div className={s.revisions}>
                <span>Révisions</span>
                <b>{article._count.revisions}</b>
              </div>
            )}
          </Card>
          {tags.data && tags.data.length > 0 && (
            <Card titre="Étiquettes" meta={f.tagSlugs.length || undefined}>
              <ChoixEtiquettes
                tags={tags.data}
                choisies={f.tagSlugs}
                onChange={(tagSlugs) => poser({ tagSlugs })}
              />
            </Card>
          )}
          <Card>
            <Field label="Sources (facultatif)">
              {(id) => (
                <Textarea
                  id={id}
                  rows={3}
                  maxLength={2000}
                  placeholder="Ex. : manga tome 25 ch. 239, création Reborn"
                  value={f.sources}
                  onChange={(e) => poser({ sources: e.target.value })}
                />
              )}
            </Field>
          </Card>
        </div>
      </div>
    </div>
  );
}
