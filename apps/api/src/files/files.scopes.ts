import { Role } from '@prisma/client';

/**
 * Carte des droits fichiers, sortie de FilesService pour être lue aussi par
 * les capacités du panel (auth/capacites.ts) sans charger le client SFTP.
 * Elle reste la seule source pour les dossiers : les capacités `fichiers.*`
 * en sont déduites, jamais recopiées (PANEL_V2 §3.3).
 */

/**
 * Cibles de rechargement autorisées : clé logique → commande console résolue +
 * racine de fichiers requise (le grade doit avoir accès à cette racine pour
 * pouvoir recharger le plugin). Le pont côté jeu ne reçoit JAMAIS de texte
 * libre — seulement une de ces commandes fixes.
 */
export const RELOAD_TARGETS: Record<
  string,
  { command: string; root: string; label: string }
> = {
  nexo: { command: 'nexo reload', root: 'plugins/Nexo', label: 'Nexo' },
  creator: {
    command: 'creator reload',
    root: 'plugins/ShinobiCore/creator-assets',
    label: 'Création de personnage',
  },
  magicspells: {
    command: 'ms reload',
    root: 'plugins/MagicSpells',
    label: 'MagicSpells',
  },
  mythicmobs: {
    command: 'mm reload',
    root: 'plugins/MythicMobs',
    label: 'MythicMobs',
  },
  modelengine: {
    command: 'meg reload',
    root: 'plugins/ModelEngine',
    label: 'ModelEngine',
  },
  emotes: {
    command: 'playemote reload',
    root: 'plugins/ShinobiCore/emotes',
    label: 'Emotes',
  },
  abilities: {
    command: 'sa reload',
    root: 'plugins/ShinobiAbilities',
    label: 'Techniques',
  },
};

/** Une racine autorisée pour un grade (chemin relatif à la base SFTP + libellé UI). */
export interface ScopeRoot {
  path: string;
  label: string;
  /** Lecture seule : ni écriture, ni suppression, ni déplacement. */
  lecture?: true;
}
/** Réponse de `GET /v1/files/scopes`. */
export interface FileScopes {
  server: string;
  /** Le grade écrit dans au moins une racine (celles sans `lecture`). */
  canWrite: boolean;
  roots: ScopeRoot[];
}

const NEXO: ScopeRoot = {
  path: 'plugins/Nexo',
  label: 'Nexo — modèles & items',
};
/** Textures et modèles : la seule partie de Nexo qui ne peut lancer aucune commande. */
const NEXO_PACK: ScopeRoot = {
  path: 'plugins/Nexo/pack',
  label: 'Nexo — textures & modèles',
};
const NEXO_ITEMS: ScopeRoot = {
  path: 'plugins/Nexo/items',
  label: 'Nexo — objets',
};
const NEXO_GLYPHS: ScopeRoot = {
  path: 'plugins/Nexo/glyphs',
  label: 'Nexo — glyphes',
};
const CREATOR: ScopeRoot = {
  path: 'plugins/ShinobiCore/creator-assets',
  label: 'Création de personnage — tenues, cheveux, yeux',
};
const EMOTES: ScopeRoot = {
  path: 'plugins/ShinobiCore/emotes',
  label: 'Emotes RP',
};
const enLecture = (r: ScopeRoot): ScopeRoot => ({ ...r, lecture: true });

/**
 * Carte de scopes fichiers PAR GRADE — source de vérité de « qui peut toucher
 * quoi ». Volontairement explicite et NON hiérarchique (un modélisateur n'est
 * pas « au-dessus » d'un dev, ils ont des périmètres différents). Les grades
 * absents de cette carte n'ont AUCUN accès fichier, même s'ils passent la garde
 * de rôle du contrôleur.
 *
 * Écrire dans `plugins/Nexo/items` revient à écrire dans la console : un objet
 * peut porter des commandes. Le graphiste n'a donc l'écriture que sur le pack.
 */
export const SCOPES: Partial<Record<Role, readonly ScopeRoot[]>> = {
  [Role.BUILDER]: [
    NEXO_PACK,
    NEXO_ITEMS,
    NEXO_GLYPHS,
    { path: 'plugins/Nexo/recipes', label: 'Nexo — recettes' },
  ].map(enLecture),
  [Role.GRAPHISTE]: [
    NEXO_PACK,
    enLecture(NEXO_ITEMS),
    enLecture(NEXO_GLYPHS),
    CREATOR,
  ],
  [Role.MODELISATEUR]: [NEXO, EMOTES, CREATOR],
  [Role.DEVELOPPEUR]: [
    NEXO,
    CREATOR,
    { path: 'plugins/MagicSpells', label: 'MagicSpells' },
    { path: 'plugins/MythicMobs', label: 'MythicMobs' },
    { path: 'plugins/ModelEngine', label: 'ModelEngine' },
    {
      path: 'plugins/ShinobiAbilities',
      label: 'Techniques — abilities.yml généré',
    },
    EMOTES,
  ],
  [Role.ADMIN]: [{ path: 'plugins', label: 'plugins/' }],
  [Role.OWNER]: [{ path: '', label: 'Serveur (racine)' }],
};

/** Fichiers qui contiennent des clés : administrateur et propriétaire seulement. */
const FICHIERS_A_CLES = ['plugins/nexo/settings.yml'];

/**
 * Plugins de l'équipe dont le `config.yml` porte un secret partagé avec l'API :
 * avec lui, on signe à la place du bot ou du serveur de jeu, changement de grade
 * compris. Fermés à tous sauf au propriétaire, copies comprises
 * (`config.yml.bak`, `config-ancien.yml`…).
 */
const DOSSIERS_A_SECRETS = [
  'plugins/shinobicore',
  'plugins/rebornconsole',
  'plugins/rebornguardian',
];
/**
 * Seule exception : les réglages courants du jeu. L'administrateur les modifie,
 * secrets masqués (files.secrets.ts), sans pouvoir déplacer ni supprimer le fichier.
 */
const REGLAGES_MASQUES = 'plugins/shinobicore/config.yml';

/** Ce grade lit-il ce fichier avec ses secrets masqués ? */
export function secretsMasquesPour(role: Role, chemin: string): boolean {
  return role !== Role.OWNER && chemin.toLowerCase() === REGLAGES_MASQUES;
}

/** Ce chemin est-il, ou contient-il, un fichier à secrets du propriétaire ? */
function aSecrets(c: string, contenu: boolean): boolean {
  if (c === REGLAGES_MASQUES) return false;
  return DOSSIERS_A_SECRETS.some(
    (d) =>
      (contenu && racineCouvre(c, d)) ||
      (c.startsWith(`${d}/`) &&
        c
          .slice(d.length + 1)
          .split('/')[0]
          .includes('config')),
  );
}

/**
 * Ce chemin est-il, ou contient-il, un fichier à clés fermé à ce grade ?
 * `contenu` : compter aussi un dossier qui en contient un (le déplacer
 * sortirait le fichier de sa protection).
 */
export function aClesPour(
  role: Role,
  chemin: string,
  contenu: boolean,
): boolean {
  if (role === Role.OWNER) return false;
  const c = chemin.toLowerCase();
  if (aSecrets(c, contenu)) return true;
  if (role === Role.ADMIN) return false;
  return FICHIERS_A_CLES.some(
    (f) => racineCouvre(f, c) || (contenu && racineCouvre(c, f)),
  );
}

/** Vrai si la racine `racine` couvre le chemin `chemin` (lui-même ou un descendant). */
export function racineCouvre(racine: string, chemin: string): boolean {
  return racine === '' || chemin === racine || chemin.startsWith(racine + '/');
}

/**
 * Zones de fichiers exposées en capacités `fichiers.<zone>` : une par cible de
 * rechargement (même clé), plus `plugins` (tout le dossier des plugins) et
 * `racine` (tout le serveur). Un grade a la zone si l'une de ses racines la
 * couvre (l'admin, qui a `plugins/`, a donc aussi `nexo`, `emotes`…) ou, pour
 * une cible de rechargement, s'y trouve (le builder, qui lit
 * `plugins/Nexo/items`, a `nexo`).
 */
export const ZONES_FICHIERS: ReadonlyArray<{ zone: string; chemin: string }> = [
  ...Object.entries(RELOAD_TARGETS).map(([zone, t]) => ({
    zone,
    chemin: t.root,
  })),
  { zone: 'plugins', chemin: 'plugins' },
  { zone: 'racine', chemin: '' },
];

/** La racine couvre le dossier d'un plugin rechargeable, ou s'y trouve. */
const touche = (r: ScopeRoot, dossier: string) =>
  racineCouvre(r.path, dossier) || racineCouvre(dossier, r.path);

/** Zones de fichiers accessibles à un grade (vide si la carte ne le connaît pas). */
export function zonesFichiersPour(role: Role): string[] {
  const roots = SCOPES[role] ?? [];
  return ZONES_FICHIERS.filter(({ zone, chemin }) =>
    roots.some((r) =>
      zone in RELOAD_TARGETS ? touche(r, chemin) : racineCouvre(r.path, chemin),
    ),
  ).map((z) => z.zone);
}

/** Vrai si le grade peut écrire dans au moins une de ses racines. */
export function ecritureFichiersPour(role: Role): boolean {
  return SCOPES[role]?.some((r) => !r.lecture) ?? false;
}

/**
 * Vrai si le grade peut recharger la cible : il écrit dans son dossier, ou dans
 * une partie de ce dossier. Un grade en lecture seule ne déclenche rien.
 */
export function peutRecharger(role: Role, cible: string): boolean {
  const dossier = RELOAD_TARGETS[cible]?.root;
  return (
    dossier !== undefined &&
    (SCOPES[role]?.some((r) => !r.lecture && touche(r, dossier)) ?? false)
  );
}
