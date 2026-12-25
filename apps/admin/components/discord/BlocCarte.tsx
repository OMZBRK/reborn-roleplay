'use client';

import { useRef, useState } from 'react';
import { DiscordMarkdown } from '@/components/DiscordPreview';
import { BoutonIcone, Mot } from '@/components/ui/Button';
import { Input, Textarea } from '@/components/ui/Field';
import { Icone } from '@/components/ui/Icone';
import { LIMITE_LIENS, type Lien } from '@/lib/discord';
import { TITRE_BLOC, type BlocEd } from './editeur';

/** Un bloc de l'annonce : texte, images, séparateur ou boutons-liens. */
export function BlocCarte({
  bloc,
  index,
  total,
  medias,
  imagesRestantes,
  mentions,
  onChange,
  onMove,
  onDelete,
  onUpload,
}: {
  bloc: BlocEd;
  index: number;
  total: number;
  medias: Record<string, string>;
  imagesRestantes: number;
  /** false : pas de bouton « @rôle » (builder, sans mention). */
  mentions: boolean;
  onChange: (patch: Partial<BlocEd>) => void;
  onMove: (d: -1 | 1) => void;
  onDelete: () => void;
  onUpload: (files: File[]) => Promise<void>;
}) {
  const [apercu, setApercu] = useState(false);
  return (
    <section className="card" aria-label={`Bloc ${index + 1}, ${TITRE_BLOC[bloc.type]}`}>
      <div className="flex min-h-12 items-center gap-1 pl-4 pr-2 pt-1 md:pl-5 md:pr-3">
        <h3 className="mr-auto text-[13px] font-medium text-fg-2">
          <span className="tabular text-fg-3">{index + 1}</span> · {TITRE_BLOC[bloc.type]}
        </h3>
        {bloc.type === 'texte' && (
          <Mot ton="neutre" aria-pressed={apercu} onClick={() => setApercu((x) => !x)}>
            Aperçu
          </Mot>
        )}
        <BoutonIcone icone="chevron-down" label="Monter" className="[&>svg]:rotate-180" disabled={index === 0} onClick={() => onMove(-1)} />
        <BoutonIcone icone="chevron-down" label="Descendre" disabled={index === total - 1} onClick={() => onMove(1)} />
        <BoutonIcone icone="trash-2" label="Supprimer le bloc" onClick={onDelete} />
      </div>
      <div className="px-4 pb-4 md:px-5 md:pb-5">
        {bloc.type === 'texte' && <Texte bloc={bloc} apercu={apercu} mentions={mentions} onChange={onChange} />}
        {bloc.type === 'images' && (
          <Images bloc={bloc} medias={medias} restantes={imagesRestantes} onChange={onChange} onUpload={onUpload} />
        )}
        {bloc.type === 'separateur' && <div className="mb-1 h-px bg-border-strong" />}
        {bloc.type === 'liens' && <Liens bloc={bloc} onChange={onChange} />}
      </div>
    </section>
  );
}

function Texte({
  bloc,
  apercu,
  mentions,
  onChange,
}: {
  bloc: BlocEd;
  apercu: boolean;
  mentions: boolean;
  onChange: (patch: Partial<BlocEd>) => void;
}) {
  const zone = useRef<HTMLTextAreaElement>(null);

  /** Insère un motif markdown autour de la sélection (`ligne` : en tête de ligne). */
  function inserer(avant: string, apres = '', ligne = false) {
    const ta = zone.current;
    const v = bloc.texte;
    const s = ta?.selectionStart ?? v.length;
    const e = ta?.selectionEnd ?? v.length;
    const debut = ligne ? v.lastIndexOf('\n', s - 1) + 1 : s;
    onChange({
      texte: ligne ? v.slice(0, debut) + avant + v.slice(debut) : v.slice(0, s) + avant + v.slice(s, e) + apres + v.slice(e),
    });
    requestAnimationFrame(() => {
      ta?.focus();
      ta?.setSelectionRange(e + avant.length, e + avant.length);
    });
  }

  if (apercu) {
    return (
      <div
        className="min-h-24 rounded-[8px] p-3 text-[15px]"
        style={{ background: '#2b2d31', color: '#dbdee1', lineHeight: 1.375, fontFamily: '"gg sans", "Noto Sans", Helvetica, Arial, sans-serif' }}
      >
        <DiscordMarkdown source={bloc.texte || ' '} />
      </div>
    );
  }

  const outils: Array<[string, () => void]> = [
    ['Titre', () => inserer('## ', '', true)],
    ['Sous-texte', () => inserer('-# ', '', true)],
    ['Gras', () => inserer('**', '**')],
    ['Italique', () => inserer('*', '*')],
    ['Liste', () => inserer('- ', '', true)],
    ['Code', () => inserer('`', '`')],
    ['#salon', () => inserer('{#retours-de-test}')],
  ];
  if (mentions) outils.push(['@rôle', () => inserer('{@Testeur}')]);

  return (
    <>
      <div className="mb-2 flex flex-wrap gap-1.5">
        {outils.map(([label, action]) => (
          <Mot key={label} onClick={action} className="!px-2.5">
            {label}
          </Mot>
        ))}
      </div>
      <Textarea
        ref={zone}
        aria-label="Texte du bloc"
        value={bloc.texte}
        onChange={(e) => onChange({ texte: e.target.value })}
        rows={Math.min(14, Math.max(3, bloc.texte.split('\n').length + 1))}
        placeholder="# titre, ## section, -# petit texte, **gras**, - liste, {#salon}"
        className="mono"
      />
    </>
  );
}

function Images({
  bloc,
  medias,
  restantes,
  onChange,
  onUpload,
}: {
  bloc: BlocEd;
  medias: Record<string, string>;
  restantes: number;
  onChange: (patch: Partial<BlocEd>) => void;
  onUpload: (files: File[]) => Promise<void>;
}) {
  const [survol, setSurvol] = useState(false);
  const [envoi, setEnvoi] = useState(false);
  const champ = useRef<HTMLInputElement>(null);

  async function envoyer(files: File[]) {
    setEnvoi(true);
    try {
      await onUpload(files);
    } finally {
      setEnvoi(false);
    }
  }

  function echanger(i: number, j: number) {
    const images = [...bloc.images];
    [images[i], images[j]] = [images[j]!, images[i]!];
    onChange({ images });
  }

  return (
    <>
      <button
        type="button"
        disabled={envoi}
        aria-busy={envoi || undefined}
        onDragOver={(e) => {
          e.preventDefault();
          setSurvol(true);
        }}
        onDragLeave={() => setSurvol(false)}
        onDrop={(e) => {
          e.preventDefault();
          setSurvol(false);
          void envoyer(Array.from(e.dataTransfer.files));
        }}
        onClick={() => champ.current?.click()}
        className={`flex w-full flex-col items-center gap-1 rounded-[8px] border border-dashed px-4 py-5 ${
          survol ? 'border-gold bg-gold-soft text-fg' : 'border-border-strong text-fg-2 hover:bg-surface-2'
        }`}
      >
        {envoi ? <span className="spin" aria-hidden /> : <Icone nom="upload" taille={18} className="text-fg-3" />}
        <span className="font-medium">{envoi ? 'Envoi…' : 'Glisse des images ou clique pour choisir'}</span>
        <span className="help">
          PNG, JPEG, WebP, GIF · 8 Mo max · encore {Math.max(0, restantes)}
        </span>
      </button>
      <input
        ref={champ}
        type="file"
        multiple
        accept="image/png,image/jpeg,image/webp,image/gif"
        className="hidden"
        onChange={(e) => {
          void envoyer(Array.from(e.target.files ?? []));
          e.target.value = '';
        }}
      />
      {bloc.images.length > 0 && (
        <ul className="mt-3 grid grid-cols-2 gap-2 sm:grid-cols-4">
          {bloc.images.map((id, i) => (
            <li key={id} className="overflow-hidden rounded-[8px] border border-border bg-background">
              {medias[id] ? (
                // eslint-disable-next-line @next/next/no-img-element
                <img src={medias[id]} alt={`Image ${i + 1}`} className="aspect-video w-full object-cover" />
              ) : (
                <div className="flex aspect-video items-center justify-center text-[13px] text-fg-3">Image {i + 1}</div>
              )}
              <div className="flex justify-between">
                <BoutonIcone icone="chevron-left" label="Avancer l’image" disabled={i === 0} onClick={() => echanger(i, i - 1)} />
                <BoutonIcone icone="x" label="Retirer l’image" onClick={() => onChange({ images: bloc.images.filter((x) => x !== id) })} />
                <BoutonIcone icone="chevron-right" label="Reculer l’image" disabled={i === bloc.images.length - 1} onClick={() => echanger(i, i + 1)} />
              </div>
            </li>
          ))}
        </ul>
      )}
    </>
  );
}

function Liens({ bloc, onChange }: { bloc: BlocEd; onChange: (patch: Partial<BlocEd>) => void }) {
  const modifier = (i: number, patch: Partial<Lien>) =>
    onChange({ liens: bloc.liens.map((x, k) => (k === i ? { ...x, ...patch } : x)) });
  return (
    <div className="flex flex-col gap-3">
      {bloc.liens.map((l, i) => (
        <div key={i} className="flex flex-wrap items-center gap-2">
          <Input
            value={l.emoji ?? ''}
            onChange={(e) => modifier(i, { emoji: e.target.value })}
            placeholder="Emoji"
            aria-label="Emoji du bouton, facultatif"
            className="!w-[72px] !px-2 text-center"
          />
          <Input
            value={l.libelle}
            maxLength={80}
            onChange={(e) => modifier(i, { libelle: e.target.value })}
            placeholder="Texte du bouton"
            aria-label="Texte du bouton"
            className="!w-auto min-w-32 flex-1"
          />
          <Input
            value={l.url}
            type="url"
            inputMode="url"
            onChange={(e) => modifier(i, { url: e.target.value })}
            placeholder="https://…"
            aria-label="Adresse du lien"
            aria-invalid={(l.url !== '' && !/^https?:\/\/\S+$/.test(l.url)) || undefined}
            className="!w-auto min-w-40 flex-[2]"
          />
          <BoutonIcone icone="trash-2" label="Retirer le bouton" onClick={() => onChange({ liens: bloc.liens.filter((_, k) => k !== i) })} />
        </div>
      ))}
      {bloc.liens.length < LIMITE_LIENS && (
        <Mot className="self-start" onClick={() => onChange({ liens: [...bloc.liens, { libelle: '', url: '' }] })}>
          <Icone nom="plus" taille={14} /> Ajouter un bouton ({bloc.liens.length} / {LIMITE_LIENS})
        </Mot>
      )}
    </div>
  );
}
