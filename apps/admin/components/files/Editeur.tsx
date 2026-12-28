'use client';

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useMemo, useRef, useState, type KeyboardEvent, type ReactNode } from 'react';
import { toast } from 'sonner';
import { BoutonIcone, Button } from '@/components/ui/Button';
import { useConfirm } from '@/components/ui/Dialog';
import { MenuPlus, type EntreeMenu } from '@/components/ui/Menu';
import { Callout, Chargement, EmptyState, ErrorState } from '@/components/ui/States';
import { deleteFile, readFile, uploadFile, writeFile } from '@/lib/files';
import { nombre } from '@/lib/format';
import { useRaccourcis } from '@/lib/raccourcis';
import type { FileContent } from '@/lib/types';
import { DoubleAuthRequise, useSansEcriture } from './DoubleAuth';
import { erreurFichier, nomDe, taille, useRefusEnvoi } from './outils';
import s from './files.module.css';

const TYPES: Record<string, string> = {
  jpg: 'jpeg',
  jpeg: 'jpeg',
  gif: 'gif',
  webp: 'webp',
  bmp: 'bmp',
};
const typeImage = (chemin: string) =>
  `image/${TYPES[chemin.split('.').pop()!.toLowerCase()] ?? 'png'}`;

/** Un fichier ouvert : texte modifiable, image en grand, ou fichier à télécharger. */
export function Editeur({
  chemin,
  fil,
  brouillon,
  onBrouillon,
  mise,
  epingle,
  onEpingler,
  onFermer,
  onSupprime,
  onChange,
}: {
  chemin: string;
  fil: ReactNode;
  /** Texte modifié, gardé par la page ; null tant que rien n'a changé. */
  brouillon: string | null;
  onBrouillon: (texte: string | null) => void;
  mise: (actions: ReactNode, contenu: ReactNode) => ReactNode;
  epingle: boolean;
  onEpingler: () => void;
  onFermer: () => void;
  /** Le fichier n'existe plus : son brouillon part avec lui. */
  onSupprime: () => void;
  onChange: () => void;
}) {
  const qc = useQueryClient();
  const { confirmer } = useConfirm();
  const remplacant = useRef<HTMLInputElement>(null);
  const cle = ['files', 'read', chemin];
  const lecture = useQuery({
    queryKey: cle,
    queryFn: () => readFile(chemin),
    refetchOnWindowFocus: false,
  });
  const f = lecture.data;
  const nom = nomDe(chemin);
  const sansCode = useSansEcriture();
  const refusEnvoi = useRefusEnvoi();
  /** Le grade écrit ici, et la session a son code à six chiffres. */
  const ecrit = !!f?.ecriture && sansCode === null;
  const modifiable = ecrit && f.kind === 'text' && f.editable;
  const texte = brouillon ?? f?.content ?? '';

  const enregistrer = useMutation({
    mutationFn: () => writeFile(chemin, texte),
    onSuccess: (r) => {
      toast.success('Fichier enregistré');
      qc.setQueryData<FileContent>(cle, (v) => v && { ...v, content: texte, size: r.size });
      onBrouillon(null);
      onChange();
    },
    onError: (e) =>
      toast.error('Le fichier n’est pas enregistré', { description: erreurFichier(e) }),
  });
  const remplacer = useMutation({
    mutationFn: (nouveau: File) => uploadFile(chemin, nouveau),
    onSuccess: () => {
      toast.success('Fichier remplacé');
      onChange();
    },
    onError: (e) => toast.error('Envoi impossible', { description: erreurFichier(e) }),
  });
  const supprimer = useMutation({
    mutationFn: () => deleteFile(chemin),
    onSuccess: () => {
      toast.success('Fichier supprimé');
      onSupprime();
      onChange();
    },
    onError: (e) => toast.error('Suppression impossible', { description: erreurFichier(e) }),
  });

  const sauver = () => {
    if (modifiable && brouillon !== null && !enregistrer.isPending) enregistrer.mutate();
  };
  useRaccourcis([{ touche: 's', ctrl: true, action: (e) => (e.preventDefault(), sauver()) }]);

  function telecharger() {
    if (!f) return;
    const donnees =
      f.encoding === 'utf8' ? f.content : Uint8Array.from(atob(f.content), (c) => c.charCodeAt(0));
    const url = URL.createObjectURL(new Blob([donnees]));
    Object.assign(document.createElement('a'), { href: url, download: nom }).click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }

  // Un gros fichier arrive vide ou coupé : le télécharger donnerait un fichier abîmé.
  const complet = !!f && (f.kind === 'text' ? f.editable : f.content !== '');
  const menu: EntreeMenu[] = f
    ? [
        ...(complet
          ? [{ cle: 'dl', label: 'Télécharger', icone: 'file-text' as const, onClick: telecharger }]
          : []),
        {
          cle: 'epingler',
          label: epingle ? 'Retirer de l’accès rapide' : 'Ajouter à l’accès rapide',
          icone: 'flag',
          onClick: onEpingler,
        },
        ...(ecrit
          ? ([
              {
                cle: 'remplacer',
                label: 'Remplacer par un fichier',
                icone: 'upload',
                onClick: () => remplacant.current?.click(),
              },
              {
                cle: 'supprimer',
                label: 'Supprimer',
                icone: 'trash-2',
                danger: true,
                onClick: () =>
                  void confirmer({
                    titre: `Supprimer « ${nom} » ?`,
                    message: 'Le fichier est supprimé du serveur, sans retour.',
                    confirmer: 'Supprimer',
                    danger: true,
                    retaper: nom,
                  }).then((ok) => ok && supprimer.mutate()),
              },
            ] as EntreeMenu[])
          : []),
      ]
    : [];

  return mise(
    <>
      <MenuPlus entrees={menu} />
      {brouillon !== null && (
        <Button variante="ghost" onClick={() => onBrouillon(null)}>
          Annuler les modifications
        </Button>
      )}
      {modifiable && (
        <Button
          variante="primary"
          raccourci="Ctrl S"
          enCours={enregistrer.isPending}
          disabled={brouillon === null}
          onClick={sauver}
        >
          Enregistrer
        </Button>
      )}
    </>,
    <section className={`card ${s.cadre} ${s.editeur}`}>
      <input
        ref={remplacant}
        type="file"
        hidden
        accept={`.${nom.split('.').pop()}`}
        onChange={(e) => {
          const nouveau = e.target.files?.[0];
          const refus = nouveau && refusEnvoi([nouveau]);
          if (refus) toast.error('Envoi impossible', { description: refus });
          else if (nouveau) remplacer.mutate(nouveau);
          e.target.value = '';
        }}
      />
      <div className={s.barre}>
        {fil}
        {f && (
          <span className="tabular whitespace-nowrap text-[13px] text-fg-3" aria-live="polite">
            {brouillon !== null ? (
              <span className="text-warning">Non enregistré</span>
            ) : (
              taille(f.size)
            )}
          </span>
        )}
        {f && !f.ecriture && <span className="tag">Lecture seule</span>}
        <BoutonIcone icone="x" label="Fermer le fichier" onClick={onFermer} />
      </div>
      {f?.ecriture && sansCode && <DoubleAuthRequise raison={sansCode} />}
      {f?.kind === 'text' ? (
        <>
          {!f.editable && (
            <div className="p-3">
              <Callout ton="neutre">
                Fichier trop long pour être modifié ici : seul le début s’affiche ({taille(f.size)}{' '}
                au total).
              </Callout>
            </div>
          )}
          <Texte
            valeur={texte}
            lectureSeule={!modifiable}
            nom={nom}
            onChange={(v) => onBrouillon(v === f.content ? null : v)}
          />
        </>
      ) : f?.kind === 'image' ? (
        <Image src={`data:${typeImage(chemin)};base64,${f.content}`} nom={nom} />
      ) : f ? (
        <EmptyState
          icone="file-text"
          titre="Ce fichier ne s’affiche pas dans le panel."
          aide={complet ? undefined : `Trop lourd pour être téléchargé d’ici (${taille(f.size)}).`}
          action={complet && <Button onClick={telecharger}>Télécharger</Button>}
        />
      ) : (
        <div className="p-4">
          {lecture.error ? (
            <ErrorState erreur={lecture.error} onReessayer={() => void lecture.refetch()} />
          ) : (
            <Chargement lignes={6} />
          )}
        </div>
      )}
    </section>,
  );
}

function Texte({
  valeur,
  lectureSeule,
  nom,
  onChange,
}: {
  valeur: string;
  lectureSeule: boolean;
  nom: string;
  onChange: (v: string) => void;
}) {
  const marge = useRef<HTMLDivElement>(null);
  const lignes = useMemo(() => valeur.split('\n').length, [valeur]);
  const numeros = useMemo(
    () => Array.from({ length: lignes }, (_, i) => i + 1).join('\n'),
    [lignes],
  );

  // Tab indente, Échap rend la main au clavier (sortir du champ).
  function touche(e: KeyboardEvent<HTMLTextAreaElement>) {
    if (e.key === 'Escape') e.currentTarget.blur();
    if (e.key !== 'Tab' || e.shiftKey || lectureSeule) return;
    e.preventDefault();
    document.execCommand('insertText', false, '  ');
  }

  return (
    <div className={s.texte}>
      <div ref={marge} className={s.numeros} aria-hidden>
        {numeros}
        {'\n\n'}
      </div>
      <textarea
        aria-label={`Contenu de ${nom}`}
        value={valeur}
        readOnly={lectureSeule}
        spellCheck={false}
        autoCapitalize="off"
        autoComplete="off"
        wrap="off"
        onChange={(e) => onChange(e.target.value)}
        onKeyDown={touche}
        onScroll={(e) => {
          marge.current!.scrollTop = e.currentTarget.scrollTop;
        }}
      />
    </div>
  );
}

/** Une texture de 16 px s'agrandit par un nombre entier : ses pixels restent nets. */
function Image({ src, nom }: { src: string; nom: string }) {
  const [t, setT] = useState<{ l: number; h: number } | null>(null);
  const facteur = t ? Math.max(1, Math.floor(288 / Math.max(t.l, t.h))) : 1;
  return (
    <div className={`${s.image} flex-col gap-4`}>
      {/* eslint-disable-next-line @next/next/no-img-element */}
      <img
        src={src}
        alt={nom}
        width={t ? t.l * facteur : undefined}
        style={{ imageRendering: facteur > 1 ? 'pixelated' : undefined }}
        onLoad={(e) => setT({ l: e.currentTarget.naturalWidth, h: e.currentTarget.naturalHeight })}
      />
      {t && (
        <span className="help tabular">
          {nombre(t.l)} × {nombre(t.h)} px{facteur > 1 && `, agrandie ${facteur} fois`}
        </span>
      )}
    </div>
  );
}
