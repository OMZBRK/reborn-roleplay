'use client';

import { useMutation } from '@tanstack/react-query';
import { useRef, useState } from 'react';
import { toast } from 'sonner';
import { Button } from '@/components/ui/Button';
import { Dialog } from '@/components/ui/Dialog';
import { Field, Input } from '@/components/ui/Field';
import { Callout } from '@/components/ui/States';
import { createAnimatedItem, type AnimatedItemResult } from '@/lib/files';
import { pluriel } from '@/lib/format';
import { erreurFichier } from './outils';

interface Planche {
  src: string;
  l: number;
  h: number;
}
const DEPART = { id: '', nom: '', anime: true, images: 1, duree: 2 };
const borner = (v: string, max: number) => Math.min(max, Math.max(1, Math.trunc(Number(v)) || 1));

/** Item animé Nexo : une planche PNG verticale donne le modèle, l'animation et l'objet. */
export function ItemAnime({ onFermer, onCree }: { onFermer: () => void; onCree: () => void }) {
  const choix = useRef<HTMLInputElement>(null);
  const [v, setV] = useState(DEPART);
  const [planche, setPlanche] = useState<Planche | null>(null);
  const [fait, setFait] = useState<AnimatedItemResult | null>(null);
  const regler = (p: Partial<typeof DEPART>) => setV((x) => ({ ...x, ...p }));

  const id = v.id.trim();
  const idValable = /^[a-z0-9_]+$/.test(id);

  const creer = useMutation({
    mutationFn: () =>
      createAnimatedItem({
        id,
        spriteBase64: planche!.src.replace(/^[^,]*,/, ''),
        name: v.nom.trim() || undefined,
        frames: v.images,
        frametime: v.duree,
        animated: v.anime,
      }),
    onSuccess: (r) => {
      setFait(r);
      onCree();
    },
    onError: (e) => toast.error('Création impossible', { description: erreurFichier(e) }),
  });
  const fermer = () => !creer.isPending && onFermer();

  function choisir(fichier: File) {
    const lecteur = new FileReader();
    lecteur.onload = () => {
      const src = String(lecteur.result);
      const img = new Image();
      img.onload = () => {
        const { naturalWidth: l, naturalHeight: h } = img;
        const n = h / l;
        const anime = n > 1 && Number.isInteger(n);
        setPlanche({ src, l, h });
        const devine = fichier.name
          .replace(/\.[^.]+$/, '')
          .toLowerCase()
          .replace(/[^a-z0-9_]+/g, '_')
          .replace(/^_+|_+$/g, '');
        setV((x) => ({ ...x, anime, images: anime ? n : 1, id: x.id || devine }));
      };
      img.onerror = () => toast.error('Cette image ne s’ouvre pas.');
      img.src = src;
    };
    lecteur.readAsDataURL(fichier);
  }

  if (fait) {
    return (
      <Dialog
        ouvert
        large
        onFermer={fermer}
        titre="Item créé"
        pied={
          <>
            <Button
              variante="ghost"
              onClick={() => {
                setFait(null);
                setPlanche(null);
                setV(DEPART);
              }}
            >
              Créer un autre
            </Button>
            <Button variante="primary" onClick={onFermer}>
              Terminé
            </Button>
          </>
        }
      >
        <div className="flex flex-col gap-4">
          <div>
            <div className="mono text-fg">{fait.itemId}</div>
            <div className="help">
              {fait.animated
                ? `Animé, ${pluriel(fait.frames, 'image')}, ${fait.frametime} ticks chacune`
                : 'Sans animation'}
              {' · '}
              {pluriel(fait.files.length, 'fichier écrit', 'fichiers écrits')}
            </div>
          </div>
          <Callout>
            {fait.reloadQueued
              ? 'Nexo se recharge. Reconnecte-toi en jeu pour voir l’item.'
              : 'Recharge Nexo, puis reconnecte-toi en jeu pour voir l’item.'}
          </Callout>
          <div>
            <div className="mb-1.5 flex items-center justify-between gap-3">
              <span className="label">Effet MagicSpells</span>
              <Button
                taille="sm"
                icone="copy"
                onClick={() =>
                  void navigator.clipboard.writeText(fait.snippet).then(
                    () => toast.success('Effet copié'),
                    () => toast.error('Copie impossible'),
                  )
                }
              >
                Copier
              </Button>
            </div>
            <pre className="mono overflow-x-auto rounded-md border border-border bg-background p-3 text-fg-2">
              {fait.snippet}
            </pre>
          </div>
        </div>
      </Dialog>
    );
  }

  return (
    <Dialog
      ouvert
      large
      onFermer={fermer}
      titre="Nouvel item animé"
      description="Une planche PNG : images carrées, empilées de haut en bas."
      pied={
        <>
          <Button variante="ghost" onClick={fermer}>
            Annuler
          </Button>
          <Button
            variante="primary"
            enCours={creer.isPending}
            disabled={!idValable || !planche}
            onClick={() => creer.mutate()}
          >
            Créer l’item
          </Button>
        </>
      }
    >
      <div className="flex flex-col gap-4">
        <div className="flex items-center gap-3">
          <input
            ref={choix}
            type="file"
            accept="image/png"
            hidden
            onChange={(e) => {
              const f = e.target.files?.[0];
              if (f) choisir(f);
              e.target.value = '';
            }}
          />
          <Button icone="upload" data-autofocus onClick={() => choix.current?.click()}>
            {planche ? 'Changer de planche' : 'Choisir une planche'}
          </Button>
          {planche && (
            <>
              {/* eslint-disable-next-line @next/next/no-img-element */}
              <img
                src={planche.src}
                alt=""
                className="h-14 w-14 rounded-md border border-border bg-background object-contain"
                style={{ imageRendering: 'pixelated' }}
              />
              <span className="help tabular">
                {planche.l} × {planche.h} px
              </span>
            </>
          )}
        </div>
        <div className="grid grid-cols-2 gap-4 max-md:grid-cols-1">
          <Field
            label="Identifiant"
            erreur={id && !idValable ? 'Minuscules, chiffres et « _ » seulement.' : null}
            aide={`nexo:${idValable ? id : '…'}`}
          >
            {(k) => (
              <Input
                id={k}
                className="mono"
                spellCheck={false}
                placeholder="slash_katon"
                value={v.id}
                aria-invalid={!!id && !idValable}
                onChange={(e) => regler({ id: e.target.value })}
              />
            )}
          </Field>
          <Field label="Nom affiché" aide="Facultatif">
            {(k) => (
              <Input id={k} value={v.nom} onChange={(e) => regler({ nom: e.target.value })} />
            )}
          </Field>
        </div>
        <label className="flex min-h-9 w-fit cursor-pointer items-center gap-2.5 text-[14px]">
          <input
            type="checkbox"
            className="check"
            checked={v.anime}
            onChange={(e) => regler({ anime: e.target.checked })}
          />
          Animer la planche
        </label>
        {v.anime && (
          <div className="grid grid-cols-2 gap-4">
            <Field label="Nombre d’images">
              {(k) => (
                <Input
                  id={k}
                  type="number"
                  min={1}
                  max={256}
                  value={v.images}
                  onChange={(e) => regler({ images: borner(e.target.value, 256) })}
                />
              )}
            </Field>
            <Field label="Durée d’une image" aide="En ticks (20 par seconde)">
              {(k) => (
                <Input
                  id={k}
                  type="number"
                  min={1}
                  max={200}
                  value={v.duree}
                  onChange={(e) => regler({ duree: borner(e.target.value, 200) })}
                />
              )}
            </Field>
          </div>
        )}
      </div>
    </Dialog>
  );
}
