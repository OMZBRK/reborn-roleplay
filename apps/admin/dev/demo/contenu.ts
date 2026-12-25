/**
 * Fichiers et Wiki simulés du mode démo : un petit serveur en mémoire (créer,
 * renommer, déplacer, supprimer), des articles et des idées modifiables. Les droits
 * par dossier sont une copie de files.scopes.ts : l'API seule fait foi.
 *
 *   ?contenu=vide      listes vides
 *   ?contenu=panne     serveur de fichiers injoignable, listes en erreur
 *   ?contenu=lent      réponses au bout de 60 s (squelettes)
 */

import type {
  DirListing,
  FileContent,
  FileScope,
  FileScopesResponse,
  Role,
  WikiEntry,
  WikiIdea,
} from '@/lib/types';
import { H, IDEES, J, MIN, T0, TAGS, WIKI, avant } from './scene';

type Corps = Record<string, unknown> | undefined;
type Peut = (capacite: string) => boolean;

/** Erreur rendue telle quelle par le mode démo (statut HTTP, message). */
export class RefusContenu extends Error {
  constructor(
    readonly status: number,
    message: string,
  ) {
    super(message);
  }
}

const scenario = () => new URLSearchParams(window.location.search).get('contenu');

// ── Fichiers ──────────────────────────────────────────────────────────

const NEXO: FileScope = { path: 'plugins/Nexo', label: 'Nexo — modèles & items' };
const PACK: FileScope = { path: 'plugins/Nexo/pack', label: 'Nexo — textures & modèles' };
const ITEMS: FileScope = { path: 'plugins/Nexo/items', label: 'Nexo — objets' };
const GLYPHES: FileScope = { path: 'plugins/Nexo/glyphs', label: 'Nexo — glyphes' };
const CREATOR: FileScope = {
  path: 'plugins/ShinobiCore/creator-assets',
  label: 'Création de personnage — tenues, cheveux, yeux',
};
const EMOTES: FileScope = { path: 'plugins/ShinobiCore/emotes', label: 'Emotes RP' };
const lecture = (r: FileScope): FileScope => ({ ...r, lecture: true });

const RACINES: Partial<Record<Role, FileScope[]>> = {
  BUILDER: [PACK, ITEMS, GLYPHES, { path: 'plugins/Nexo/recipes', label: 'Nexo — recettes' }].map(lecture),
  GRAPHISTE: [PACK, lecture(ITEMS), lecture(GLYPHES), CREATOR],
  MODELISATEUR: [NEXO, EMOTES, CREATOR],
  DEVELOPPEUR: [
    NEXO,
    CREATOR,
    { path: 'plugins/MagicSpells', label: 'MagicSpells' },
    { path: 'plugins/MythicMobs', label: 'MythicMobs' },
    { path: 'plugins/ModelEngine', label: 'ModelEngine' },
    { path: 'plugins/ShinobiAbilities', label: 'Techniques — abilities.yml généré' },
    EMOTES,
  ],
  ADMIN: [{ path: 'plugins', label: 'plugins/' }],
  OWNER: [{ path: '', label: 'Serveur (racine)' }],
};

const PARCHEMIN =
  'iVBORw0KGgoAAAANSUhEUgAAABAAAAAQCAYAAAAf8/9hAAAAg0lEQVR42mNgoBAwwhheBjL/kSW2XXjCiMzHJc8Ck1yyrIvhxZ0rEMkNBxgYGBj+o9sGUwOT33bhCSMLLqctWdaFwo+JKsOqDqcBMNcQAkz4JO9UbWK4U7WJfAMocgGyzfhcQTsXqLT5YWVT3QUs+CTx2UzQAGhqI9+Afece0SczUQwAqAM4fU40W/0AAAAASUVORK5CYII=';
const YAML = `# Parchemins remis par les maîtres (docs/gameplay)
parchemin_katon:
  itemname: "<gold>Parchemin : Katon"
  material: PAPER
  lore:
    - "<gray>Nature du feu"
    - "<gray>Se lit devant son maître."
  Pack:
    model: reborn:item/parchemin_katon

parchemin_suiton:
  itemname: "<aqua>Parchemin : Suiton"
  material: PAPER
  lore:
    - "<gray>Nature de l’eau"
  Pack:
    model: reborn:item/parchemin_suiton

parchemin_doton:
  itemname: "<#a07a4f>Parchemin : Doton"
  material: PAPER
  Pack:
    model: reborn:item/parchemin_doton
`;

interface Fichier {
  size: number;
  le: string;
  contenu?: string;
}
/** Chemin → fichier, ou null pour un dossier vide créé à la main. */
const DISQUE = new Map<string, Fichier | null>(
  (
    [
      ['server.properties', 1420, 9 * J],
      ['plugins/Nexo/config.yml', 8_214, 12 * J],
      ['plugins/Nexo/items/parchemins.yml', YAML.length, 26 * H],
      ['plugins/Nexo/items/sacs.yml', 2_388, 3 * J],
      ['plugins/Nexo/items/masques.yml', 1_902, 2 * J],
      ['plugins/Nexo/items/bandeaux.yml', 3_054, 5 * J],
      ['plugins/Nexo/glyphs/hud.yml', 912, 20 * J],
      ['plugins/Nexo/recipes/etabli.yml', 1_310, 15 * J],
      ['plugins/Nexo/pack/pack.png', 214, 40 * J],
      ['plugins/Nexo/pack/pack.zip', 18_874_368, 26 * H],
      ['plugins/Nexo/pack/assets/reborn/textures/item/parchemin_katon.png', 214, 26 * H],
      ['plugins/Nexo/pack/assets/reborn/textures/item/parchemin_suiton.png', 214, 26 * H],
      ['plugins/Nexo/pack/assets/reborn/textures/item/masque_anbu_ours.png', 1_204, 2 * J],
      ['plugins/Nexo/pack/assets/reborn/models/item/parchemin_katon.json', 168, 26 * H],
      ['plugins/MagicSpells/spells-katon.yml', 14_820, 28 * H],
      ['plugins/MagicSpells/spells-taijutsu.yml', 22_106, 4 * J],
      ['plugins/ModelEngine/blueprints/kirin.bbmodel', 1_482_113, 4 * J],
      ['plugins/MythicMobs/Mobs/ours.yml', 1_844, 6 * J],
      ['plugins/ShinobiAbilities/abilities.yml', 612_400, 28 * H],
      ['plugins/ShinobiCore/creator-assets/tenues/genin_konoha.png', 2_118, 2 * H],
      ['plugins/ShinobiCore/emotes/saluer.json', 5_310, 9 * J],
    ] as const
  ).map(([chemin, size, ilYa]) => [chemin, { size, le: avant(ilYa) }]),
);

/** Nom présent sur le disque simulé : dossier déduit des chemins, ou fichier. */
const sous = (dossier: string) => (dossier ? `${dossier}/` : '');

function lister(dossier: string, racines: FileScope[]): DirListing {
  if (dossier === '' && !(racines.length === 1 && racines[0]!.path === '')) {
    return {
      path: '',
      parent: null,
      ecriture: false,
      entries: racines.map((r) => ({ name: r.label, path: r.path, type: 'dir', size: 0, modified: avant(0) })),
    };
  }
  const base = sous(dossier);
  const vus = new Map<string, DirListing['entries'][number]>();
  for (const [chemin, f] of DISQUE) {
    if (!chemin.startsWith(base) || chemin === dossier) continue;
    const [nom, ...suite] = chemin.slice(base.length).split('/');
    const dir = suite.length > 0 || f === null;
    const deja = vus.get(nom!);
    const le = f?.le ?? avant(0);
    if (deja && deja.modified >= le) continue;
    vus.set(nom!, { name: nom!, path: base + nom, type: dir ? 'dir' : 'file', size: dir ? 0 : f!.size, modified: le });
  }
  const racine = racines.some((r) => r.path === dossier);
  return {
    path: dossier,
    parent: racine ? (dossier === '' ? null : '') : dossier.slice(0, Math.max(0, dossier.lastIndexOf('/'))),
    ecriture: racines.some((r) => !r.lecture && couvre(r.path, dossier)),
    entries: [...vus.values()],
  };
}

const couvre = (racine: string, chemin: string) =>
  racine === '' || chemin === racine || chemin.startsWith(`${racine}/`);

function lire(chemin: string, ecriture: boolean): FileContent {
  const f = DISQUE.get(chemin);
  if (!f) throw new RefusContenu(404, 'Fichier introuvable.');
  const base = { path: chemin, size: f.size, ecriture };
  if (/\.(zip|bbmodel)$/.test(chemin)) return { ...base, encoding: 'base64', content: '', editable: false, kind: 'binary' };
  if (/\.png$/.test(chemin)) {
    return { ...base, encoding: 'base64', content: f.contenu ?? PARCHEMIN, editable: false, kind: 'image' };
  }
  const long = f.size > 400_000;
  return {
    ...base,
    encoding: 'utf8',
    content: f.contenu ?? (long ? YAML.repeat(12) : YAML),
    editable: !long,
    kind: 'text',
  };
}

const CIBLES = [
  { key: 'nexo', label: 'Nexo' },
  { key: 'creator', label: 'Création de personnage' },
  { key: 'magicspells', label: 'MagicSpells' },
  { key: 'mythicmobs', label: 'MythicMobs' },
  { key: 'modelengine', label: 'ModelEngine' },
  { key: 'emotes', label: 'Emotes' },
  { key: 'abilities', label: 'Techniques' },
];

function fichiers(methode: string, quoi: string, p: URLSearchParams, corps: Corps, role: Role, peut: Peut): unknown {
  const racines = RACINES[role] ?? [];
  if (quoi === 'scopes') {
    const r: FileScopesResponse = { server: 'Reborn · Développement', canWrite: racines.some((x) => !x.lecture), roots: racines };
    return r;
  }
  if (quoi === 'reload-targets') return CIBLES.filter((t) => peut('fichiers.ecrire') && peut(`fichiers.${t.key}`));
  if (quoi === 'reload') {
    const cible = CIBLES.find((t) => t.key === corps?.target);
    return { queued: true, message: `Rechargement de ${cible?.label} envoyé au serveur.` };
  }

  const chemin = p.get('path') ?? String(corps?.path ?? corps?.from ?? '');
  const ecrit = racines.some((r) => !r.lecture && couvre(r.path, chemin));
  if (chemin !== '' && !racines.some((r) => couvre(r.path, chemin))) {
    throw new RefusContenu(403, 'Chemin hors périmètre autorisé.');
  }
  if (quoi === 'list') return scenario() === 'vide' ? { ...lister(chemin, racines), entries: [] } : lister(chemin, racines);
  if (quoi === 'read') return lire(chemin, ecrit);
  if (quoi === 'nexo') {
    const id = String(corps?.id);
    DISQUE.set(`plugins/Nexo/items/${id}.yml`, { size: 96, le: avant(0) });
    return {
      itemId: `nexo:${id}`,
      animated: !!corps?.animated,
      frames: Number(corps?.frames ?? 1),
      frametime: Number(corps?.frametime ?? 2),
      files: ['a', 'b', 'c', 'd'],
      reloadQueued: true,
      snippet: `effects:\n  objet:\n    position: caster\n    effect: itemdisplay\n    item: nexo:${id}\n    duration: 20\n`,
    };
  }
  if (!ecrit) throw new RefusContenu(403, 'Ton grade lit ce dossier sans pouvoir y écrire.');

  if (quoi === 'write' || quoi === 'upload') {
    const contenu = String(corps?.content ?? corps?.contentBase64 ?? '');
    DISQUE.set(chemin, { size: contenu.length, le: avant(0), contenu });
    return { path: chemin, size: contenu.length };
  }
  if (quoi === 'mkdir') {
    DISQUE.set(chemin, null);
    return { created: true, path: chemin };
  }
  if (quoi === 'move') {
    const vers = String(corps?.to ?? '');
    if (DISQUE.has(vers)) throw new RefusContenu(400, 'La destination existe déjà.');
    for (const [c, f] of [...DISQUE]) {
      if (!couvre(chemin, c)) continue;
      DISQUE.delete(c);
      DISQUE.set(vers + c.slice(chemin.length), f);
    }
    return { moved: true, from: chemin, to: vers };
  }
  if (methode === 'DELETE') {
    DISQUE.delete(chemin);
    return { deleted: true };
  }
  return { ok: true };
}

// ── Wiki et idées ─────────────────────────────────────────────────────

const articles: WikiEntry[] = [...WIKI];
const idees: WikiIdea[] = [...IDEES];

function wiki(methode: string, b: string | undefined, c: string | undefined, p: URLSearchParams, corps: Corps): unknown {
  const vide = scenario() === 'vide';
  if (b === 'tags') return vide ? [] : TAGS;
  if (b === 'ideas') {
    if (methode === 'POST') {
      const i = { id: `i-${idees.length + 1}`, status: 'PROPOSED', category: null, linkedEntryId: null, linkedEntry: null, createdById: null, createdAt: avant(0), updatedAt: avant(0), ...corps } as WikiIdea;
      idees.unshift(i);
      return i;
    }
    if (methode === 'PATCH') return Object.assign(idees.find((i) => i.id === c) ?? {}, corps, { updatedAt: avant(0) });
    const statut = p.get('status');
    return vide ? [] : idees.filter((i) => !statut || i.status === statut).map((i) => ({ ...i }));
  }
  const champs = () => {
    const { tagSlugs, ...reste } = corps ?? {};
    return { ...reste, tags: TAGS.filter((t) => ((tagSlugs as string[]) ?? []).includes(t.slug)), updatedAt: avant(0) };
  };
  if (!c) {
    if (methode === 'POST') {
      const e = { id: `w-${articles.length + 1}`, slug: 'article', summary: null, sources: null, createdById: null, createdAt: avant(0), _count: { revisions: 1 }, ...champs() } as unknown as WikiEntry;
      articles.unshift(e);
      return e;
    }
    const q = (p.get('q') ?? '').toLowerCase();
    const tags = p.get('tag')?.split(',') ?? [];
    return vide
      ? []
      : articles
          .filter((w) => !q || `${w.title} ${w.summary ?? ''} ${w.body}`.toLowerCase().includes(q))
          .filter((w) => !p.get('status') || w.status === p.get('status'))
          .filter((w) => tags.length === 0 || w.tags.some((t) => tags.includes(t.slug)))
          .map(({ _count: _c, ...w }) => w);
  }
  const i = articles.findIndex((x) => x.id === c);
  if (i < 0) throw new RefusContenu(404, 'Article introuvable.');
  if (methode === 'DELETE') {
    articles.splice(i, 1);
    return { deleted: true };
  }
  if (methode === 'PATCH') {
    articles[i] = { ...articles[i]!, ...champs(), _count: { revisions: (articles[i]!._count?.revisions ?? 0) + 1 } } as WikiEntry;
  }
  return articles[i];
}

/** Réponse des routes /files et /wiki. */
export async function contenuDemo(
  methode: string,
  [a, b, c]: string[],
  p: URLSearchParams,
  corps: Corps,
  role: Role,
  peut: Peut,
): Promise<unknown> {
  const s = scenario();
  if (s === 'lent' && b !== 'scopes') await new Promise((r) => window.setTimeout(r, MIN));
  if (s === 'panne' && methode === 'GET' && b !== 'scopes' && b !== 'reload-targets') {
    throw new RefusContenu(503, a === 'files' ? 'Serveur de fichiers injoignable.' : 'Le serveur ne répond pas. Réessaie dans un instant.');
  }
  if (a === 'files') return fichiers(methode, b ?? '', p, corps, role, peut);
  return wiki(methode, b, c, p, corps);
}
