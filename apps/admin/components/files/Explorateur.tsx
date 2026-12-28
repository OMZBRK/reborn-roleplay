'use client';

import { useMutation, useQuery } from '@tanstack/react-query';
import dynamic from 'next/dynamic';
import { useMemo, useRef, useState, type ReactNode } from 'react';
import { toast } from 'sonner';
import { Dessin } from '@/components/contenu/Dessin';
import { BoutonIcone, Button } from '@/components/ui/Button';
import { DataTable, type Colonne } from '@/components/ui/DataTable';
import { useConfirm } from '@/components/ui/Dialog';
import { InputRecherche, Select } from '@/components/ui/Field';
import { Icone } from '@/components/ui/Icone';
import { Menu, MenuPlus, type EntreeMenu } from '@/components/ui/Menu';
import { EmptyState } from '@/components/ui/States';
import { deleteFile, listDir, mkdir, moveFile, uploadFile, writeFile } from '@/lib/files';
import { dateHeure, pluriel } from '@/lib/format';
import type { FileEntry } from '@/lib/types';
import { DoubleAuthRequise, useSansEcriture } from './DoubleAuth';
import {
  dossierDe,
  erreurFichier,
  joindre,
  nomDe,
  nomValable,
  taille,
  useRefusEnvoi,
  type Epingle,
} from './outils';
import s from './files.module.css';

const ItemAnime = dynamic(() => import('./ItemAnime').then((m) => m.ItemAnime), { ssr: false });

export interface Tri {
  cle: 'name' | 'size' | 'modified';
  sens: 1 | -1;
}
/** Un très gros dossier s'affiche par tranches. */
const TRANCHE = 200;
const IMAGE = /\.(png|jpe?g|gif|webp|bmp)$/i;

/** Un dossier du serveur : liste, sélection, création, envoi, déplacement, suppression. */
export function Explorateur({
  chemin,
  fil,
  ecriture: gradeEcrit,
  nexo,
  tri,
  onTri,
  mise,
  estEpingle,
  onEpingler,
  onOuvrir,
  onChange,
}: {
  chemin: string;
  fil: ReactNode;
  /** Le grade écrit dans ce dossier. */
  ecriture: boolean;
  /** Il écrit dans le pack et les objets Nexo : l'item animé est proposé. */
  nexo: boolean;
  tri: Tri;
  onTri: (t: Tri) => void;
  /** Mise en page : actions dans l'en-tête, contenu à droite des lieux. */
  mise: (actions: ReactNode, contenu: ReactNode) => ReactNode;
  estEpingle: (chemin: string) => boolean;
  onEpingler: (e: Epingle) => void;
  onOuvrir: (e: { path: string; type: 'dir' | 'file' }) => void;
  onChange: () => void;
}) {
  // Sans double authentification, la page se lit et ne propose aucun geste.
  const sansCode = useSansEcriture();
  const ecriture = gradeEcrit && sansCode === null;
  const refusEnvoi = useRefusEnvoi();
  const { confirmer, demander } = useConfirm();
  const envoi = useRef<HTMLInputElement>(null);
  const [recherche, setRecherche] = useState('');
  const [coches, setCoches] = useState<ReadonlySet<string>>(new Set());
  const [visibles, setVisibles] = useState(TRANCHE);
  const [animer, setAnimer] = useState(false);
  const [survol, setSurvol] = useState(false);

  const liste = useQuery({ queryKey: ['files', 'list', chemin], queryFn: () => listDir(chemin) });
  const entrees = useMemo(() => liste.data?.entries ?? [], [liste.data]);

  const filtrees = useMemo(() => {
    const q = recherche.trim().toLowerCase();
    const valeur = (e: FileEntry) => (tri.cle === 'size' ? e.size : Date.parse(e.modified) || 0);
    return entrees
      .filter((e) => !q || e.name.toLowerCase().includes(q))
      .sort((a, b) =>
        a.type !== b.type
          ? a.type === 'dir'
            ? -1
            : 1
          : tri.sens *
            (tri.cle === 'name'
              ? a.name.localeCompare(b.name, 'fr', { numeric: true })
              : valeur(a) - valeur(b)),
      );
  }, [entrees, recherche, tri]);
  const choix = filtrees.filter((e) => coches.has(e.path));
  const tout = filtrees.length > 0 && choix.length === filtrees.length;

  // ── Gestes ──

  /** Lance un geste, dit le résultat, rafraîchit la liste. */
  const geste = useMutation({
    mutationFn: async (g: {
      faire: () => Promise<unknown>;
      fait: string;
      echec: string;
      detail?: string;
    }) => {
      await g.faire();
      return g;
    },
    onSuccess: (g) => toast.success(g.fait, { description: g.detail }),
    onError: (e, g) => toast.error(g.echec, { description: erreurFichier(e) }),
    onSettled: onChange,
  });

  /** Même geste sur plusieurs éléments : compte les réussites, nomme les échecs. */
  async function enLot(
    elements: { nom: string; faire: () => Promise<unknown> }[],
    fait: (n: number) => string,
  ) {
    const r = await Promise.allSettled(elements.map((e) => e.faire()));
    const rates = elements.filter((_, i) => r[i]!.status === 'rejected');
    const reussis = elements.length - rates.length;
    if (reussis > 0) toast.success(fait(reussis));
    if (rates.length > 0) {
      const premier = r.find((x) => x.status === 'rejected') as PromiseRejectedResult;
      toast.error(`Échec : ${rates.map((e) => e.nom).join(', ')}`, {
        description: erreurFichier(premier.reason),
      });
    }
    setCoches(new Set());
    onChange();
  }

  async function creer(genre: 'fichier' | 'dossier') {
    const dossier = genre === 'dossier';
    const nom = await demander({
      titre: dossier ? 'Nouveau dossier' : 'Nouveau fichier',
      label: dossier ? 'Nom du dossier' : 'Nom du fichier',
      placeholder: dossier ? undefined : 'Ex. : fight1.png.mcmeta',
      confirmer: dossier ? 'Créer le dossier' : 'Créer le fichier',
      aide: `Dans ${chemin || 'la racine du serveur'}`,
      valider: (v) =>
        nomValable(v) ??
        (entrees.some((e) => e.name === v) ? 'Ce nom est déjà pris dans ce dossier.' : null),
    });
    if (!nom) return;
    const cible = joindre(chemin, nom);
    geste.mutate(
      {
        faire: () => (dossier ? mkdir(cible) : writeFile(cible, '')),
        fait: dossier ? 'Dossier créé' : 'Fichier créé',
        echec: 'Création impossible',
      },
      { onSuccess: () => !dossier && onOuvrir({ path: cible, type: 'file' }) },
    );
  }

  async function envoyer(fichiers: File[]) {
    if (fichiers.length === 0) return;
    const refus = refusEnvoi(fichiers);
    if (refus) {
      toast.error('Envoi impossible', { description: refus });
      return;
    }
    const deja = fichiers.filter((f) => entrees.some((e) => e.name === f.name)).map((f) => f.name);
    if (
      deja.length > 0 &&
      !(await confirmer({
        titre:
          deja.length === 1 ? `Remplacer « ${deja[0]} » ?` : `Remplacer ${deja.length} fichiers ?`,
        message: deja.length === 1 ? 'Ce fichier existe déjà dans le dossier.' : deja.join(', '),
        confirmer: 'Remplacer',
      }))
    ) {
      return;
    }
    geste.mutate({
      // L'un après l'autre : le serveur ouvre une connexion par envoi.
      faire: async () => {
        for (const f of fichiers) await uploadFile(joindre(chemin, f.name), f);
      },
      fait: fichiers.length === 1 ? 'Fichier envoyé' : `${fichiers.length} fichiers envoyés`,
      echec: 'Envoi impossible',
    });
  }

  async function renommer(e: FileEntry) {
    const nom = await demander({
      titre: `Renommer « ${e.name} »`,
      label: 'Nouveau nom',
      valeurInitiale: e.name,
      confirmer: 'Renommer',
      valider: nomValable,
    });
    if (!nom || nom === e.name) return;
    geste.mutate({
      faire: () => moveFile(e.path, joindre(dossierDe(e.path), nom)),
      fait: 'Renommé',
      detail: nom,
      echec: 'Impossible de renommer',
    });
  }

  async function deplacer(elements: FileEntry[]) {
    const vers = await demander({
      titre:
        elements.length === 1
          ? `Déplacer « ${elements[0]!.name} »`
          : `Déplacer ${elements.length} éléments`,
      label: 'Dossier de destination',
      aide: 'Chemin complet du dossier',
      valeurInitiale: chemin,
      confirmer: 'Déplacer',
    });
    if (vers === null || vers === chemin) return;
    void enLot(
      elements.map((e) => ({ nom: e.name, faire: () => moveFile(e.path, joindre(vers, e.name)) })),
      (n) =>
        `${pluriel(n, 'élément déplacé', 'éléments déplacés')} vers ${nomDe(vers) || 'la racine'}`,
    );
  }

  async function supprimer(elements: FileEntry[]) {
    const fichiers = elements.filter((e) => e.type === 'file');
    const dossiers = elements.length - fichiers.length;
    if (fichiers.length === 0) {
      toast.error('Un dossier ne se supprime pas depuis le panel.');
      return;
    }
    const nom = fichiers.length === 1 ? fichiers[0]!.name : pluriel(fichiers.length, 'fichier');
    const ok = await confirmer({
      titre: fichiers.length === 1 ? `Supprimer « ${nom} » ?` : `Supprimer ${nom} ?`,
      message: `${fichiers.length === 1 ? 'Le fichier est supprimé' : 'Les fichiers sont supprimés'} du serveur, sans retour.${
        dossiers > 0 ? ` ${pluriel(dossiers, 'dossier laissé', 'dossiers laissés')} en place.` : ''
      }`,
      confirmer: 'Supprimer',
      danger: true,
      retaper: nom,
    });
    if (!ok) return;
    void enLot(
      fichiers.map((e) => ({ nom: e.name, faire: () => deleteFile(e.path) })),
      (n) => pluriel(n, 'fichier supprimé', 'fichiers supprimés'),
    );
  }

  const copier = (texte: string, fait: string) =>
    void navigator.clipboard.writeText(texte).then(
      () => toast.success(fait),
      () => toast.error('Copie impossible'),
    );

  function menu(e: FileEntry): EntreeMenu[] {
    return [
      { cle: 'ouvrir', label: 'Ouvrir', icone: 'arrow-up-right', onClick: () => onOuvrir(e) },
      {
        cle: 'epingler',
        label: estEpingle(e.path) ? 'Retirer de l’accès rapide' : 'Ajouter à l’accès rapide',
        icone: 'flag',
        onClick: () => onEpingler({ path: e.path, name: e.name, type: e.type }),
      },
      {
        cle: 'nom',
        label: 'Copier le nom',
        icone: 'copy',
        onClick: () => copier(e.name, 'Nom copié'),
      },
      {
        cle: 'chemin',
        label: 'Copier le chemin',
        icone: 'copy',
        onClick: () => copier(e.path, 'Chemin copié'),
      },
      ...(ecriture
        ? ([
            {
              cle: 'renommer',
              label: 'Renommer',
              icone: 'pencil',
              onClick: () => void renommer(e),
            },
            {
              cle: 'deplacer',
              label: 'Déplacer',
              icone: 'folder',
              onClick: () => void deplacer([e]),
            },
          ] as EntreeMenu[])
        : []),
      ...(ecriture && e.type === 'file'
        ? ([
            {
              cle: 'supprimer',
              label: 'Supprimer',
              icone: 'trash-2',
              danger: true,
              onClick: () => void supprimer([e]),
            },
          ] as EntreeMenu[])
        : []),
    ];
  }

  // ── Liste ──

  const enTeteTri = (cle: Tri['cle'], label: string) => (
    <button
      type="button"
      className={s.trier}
      data-actif={tri.cle === cle || undefined}
      aria-label={`Trier par ${label.toLowerCase()}`}
      onClick={() =>
        onTri({ cle, sens: tri.cle === cle ? (tri.sens === 1 ? -1 : 1) : cle === 'name' ? 1 : -1 })
      }
    >
      {label}
      {tri.cle === cle && (
        <Icone
          nom="chevron-down"
          taille={14}
          className={tri.sens === 1 ? 'rotate-180' : undefined}
        />
      )}
    </button>
  );
  function cocher(cles: string[], oui: boolean) {
    setCoches((c) => {
      const suite = new Set(c);
      for (const k of cles)
        if (oui) suite.add(k);
        else suite.delete(k);
      return suite;
    });
  }

  const colonnes: Colonne<FileEntry>[] = [
    ...(ecriture
      ? [
          {
            cle: 'choix',
            largeur: '34px',
            titre: (
              <input
                type="checkbox"
                className="check"
                aria-label="Tout sélectionner"
                checked={tout}
                onChange={() =>
                  cocher(
                    filtrees.map((e) => e.path),
                    !tout,
                  )
                }
              />
            ),
            rendu: (e: FileEntry) => (
              <input
                type="checkbox"
                className="check"
                aria-label={`Sélectionner ${e.name}`}
                checked={coches.has(e.path)}
                onChange={() => cocher([e.path], !coches.has(e.path))}
              />
            ),
          },
        ]
      : []),
    {
      cle: 'nom',
      titre: enTeteTri('name', 'Nom'),
      principal: true,
      souple: true,
      rendu: (e) => (
        <span className={s.nom} data-genre={e.type}>
          {e.type === 'dir' ? (
            <Icone nom="folder" taille={18} />
          ) : (
            <Dessin nom={IMAGE.test(e.name) ? 'image' : 'fichier'} taille={18} />
          )}
          <span className="truncate" title={e.name}>
            {e.name}
          </span>
          {estEpingle(e.path) && <Icone nom="flag" taille={13} />}
        </span>
      ),
    },
    {
      cle: 'taille',
      titre: enTeteTri('size', 'Taille'),
      align: 'droite',
      serre: true,
      rendu: (e) => (e.type === 'file' ? <span className="tabular">{taille(e.size)}</span> : null),
    },
    {
      cle: 'date',
      titre: enTeteTri('modified', 'Modifié'),
      serre: true,
      rendu: (e) => (e.modified ? <span className="tabular">{dateHeure(e.modified)}</span> : null),
    },
    {
      cle: 'menu',
      titre: <span className="sr-only">Actions</span>,
      align: 'droite',
      largeur: '52px',
      rendu: (e) => <MenuPlus discret label={`Actions de ${e.name}`} entrees={menu(e)} />,
    },
  ];

  const actions = ecriture && (
    <>
      <MenuNouveau
        entrees={[
          {
            cle: 'fichier',
            label: 'Fichier',
            icone: 'file-text',
            onClick: () => void creer('fichier'),
          },
          {
            cle: 'dossier',
            label: 'Dossier',
            icone: 'folder',
            onClick: () => void creer('dossier'),
          },
          ...(nexo
            ? [
                {
                  cle: 'item',
                  label: 'Item animé Nexo',
                  icone: 'sparkles' as const,
                  onClick: () => setAnimer(true),
                },
              ]
            : []),
        ]}
      />
      <Button
        variante="primary"
        icone="upload"
        enCours={geste.isPending}
        onClick={() => envoi.current?.click()}
      >
        <span>
          Envoyer<span className="max-sm:sr-only"> des fichiers</span>
        </span>
      </Button>
    </>
  );

  return mise(
    actions,
    <>
      <section
        className={`card ${s.cadre}`}
        onDragOver={(e) => {
          if (!ecriture || !e.dataTransfer.types.includes('Files')) return;
          e.preventDefault();
          setSurvol(true);
        }}
        onDragLeave={(e) => !e.currentTarget.contains(e.relatedTarget as Node) && setSurvol(false)}
        onDrop={(e) => {
          if (!ecriture) return;
          e.preventDefault();
          setSurvol(false);
          void envoyer(Array.from(e.dataTransfer.files));
        }}
      >
        {gradeEcrit && sansCode && <DoubleAuthRequise raison={sansCode} />}
        {survol && <div className={s.depot}>Déposer pour envoyer dans ce dossier</div>}
        <input
          ref={envoi}
          type="file"
          multiple
          hidden
          onChange={(e) => {
            void envoyer(Array.from(e.target.files ?? []));
            e.target.value = '';
          }}
        />

        {choix.length > 0 ? (
          <div className={s.barre} data-choix role="toolbar" aria-label="Sélection">
            <span className="flex-1 text-[14px] font-medium">
              {pluriel(choix.length, 'sélectionné')}
            </span>
            <Button taille="sm" icone="folder" onClick={() => void deplacer(choix)}>
              Déplacer
            </Button>
            <Button
              taille="sm"
              variante="danger"
              icone="trash-2"
              onClick={() => void supprimer(choix)}
            >
              Supprimer
            </Button>
            <BoutonIcone
              icone="x"
              label="Annuler la sélection"
              onClick={() => setCoches(new Set())}
            />
          </div>
        ) : (
          <div className={s.barre}>
            {fil}
            <div className={s.outils}>
              <InputRecherche
                raccourci="/"
                placeholder="Rechercher"
                aria-label="Rechercher dans ce dossier"
                value={recherche}
                onChange={(e) => setRecherche(e.target.value)}
              />
              <span className={s.tri}>
                <Select
                  aria-label="Trier"
                  value={`${tri.cle}:${tri.sens}`}
                  onChange={(e) => {
                    const [cle, sens] = e.target.value.split(':');
                    onTri({ cle: cle as Tri['cle'], sens: Number(sens) as 1 | -1 });
                  }}
                >
                  <option value="name:1">Nom, A à Z</option>
                  <option value="name:-1">Nom, Z à A</option>
                  <option value="modified:-1">Plus récents</option>
                  <option value="modified:1">Plus anciens</option>
                  <option value="size:-1">Plus lourds</option>
                  <option value="size:1">Plus légers</option>
                </Select>
              </span>
            </div>
            <BoutonIcone
              icone="refresh-cw"
              label="Actualiser"
              disabled={liste.isFetching}
              onClick={() =>
                void liste.refetch().then((r) => r.isSuccess && toast.success('Dossier actualisé'))
              }
            />
          </div>
        )}

        {liste.error && !liste.data ? (
          <div className="p-4">
            <DataTable
              label="Fichiers"
              colonnes={[]}
              cle={(e: FileEntry) => e.path}
              erreur={liste.error}
              onReessayer={() => void liste.refetch()}
            />
          </div>
        ) : (
          <DataTable
            label="Fichiers du dossier"
            colonnes={colonnes}
            lignes={filtrees.slice(0, visibles)}
            cle={(e) => e.path}
            onOuvrir={onOuvrir}
            chargement={liste.isLoading}
            vide={
              <EmptyState
                icone={recherche ? 'search' : 'folder'}
                titre={recherche ? 'Aucun fichier à ce nom.' : 'Ce dossier est vide.'}
                aide={
                  !recherche && ecriture ? 'Dépose des fichiers ici pour les envoyer.' : undefined
                }
              />
            }
            pied={
              filtrees.length > 0 && (
                <>
                  <span>
                    {[
                      [filtrees.filter((e) => e.type === 'dir').length, 'dossier'] as const,
                      [filtrees.filter((e) => e.type === 'file').length, 'fichier'] as const,
                    ]
                      .filter(([n]) => n > 0)
                      .map(([n, mot]) => pluriel(n, mot))
                      .join(', ')}
                  </span>
                  {filtrees.length > visibles && (
                    <Button taille="sm" onClick={() => setVisibles((v) => v + TRANCHE)}>
                      Afficher plus
                    </Button>
                  )}
                </>
              )
            }
          />
        )}
      </section>
      {animer && <ItemAnime onFermer={() => setAnimer(false)} onCree={onChange} />}
    </>,
  );
}

function MenuNouveau({ entrees }: { entrees: EntreeMenu[] }) {
  return (
    <Menu label="Nouveau" className="btn" entrees={entrees}>
      <Icone nom="plus" taille={16} />
      Nouveau
      <Icone nom="chevron-down" taille={14} />
    </Menu>
  );
}
