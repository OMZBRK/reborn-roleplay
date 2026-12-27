import {
  estObjet,
  lireResultat,
  nombre,
  texte,
  type Brut,
  type ResultatCommande,
} from '../console/console.echange';

/**
 * Objet `pont` de `POST /v1/game/console/echange` (docs/technique/CREATURES.md
 * §4) : types et lecture tolérante. Un module ou une issue illisible est écarté
 * seul ; un pont illisible vaut un pont absent. L'échange, lui, répond toujours.
 */

export const VERSION_PONT = 1;
export const MODULES_MAX = 8;
export const RESULTATS_MAX = 50;
/** Tailles au plus, en octets. RebornConsole retire déjà ce qui dépasse. */
export const ETAT_OCTETS_MAX = 16 * 1024;
export const DETAIL_OCTETS_MAX = 48 * 1024;
/** Âge d'un relevé au plus : une journée. Au-delà, le nombre n'apprend plus rien. */
const AGE_MAX_MS = 24 * 3600 * 1000;

/** Bornes communes à tous les modules. */
export const NOM_MONDE_MAX = 128;
export const COORDONNEE = [-30_000_000, 30_000_000] as const;

const NOM_MODULE = /^[a-z][a-z0-9_]{1,31}$/;

export interface ModuleRecu {
  module: string;
  version: string | null;
  empreinte: string | null;
  /** Null : non joint (personne ne regarde), ou illisible. */
  etat: Brut | null;
  detail: Brut | null;
}

export interface PontRecu {
  /**
   * Null : le serveur démarre encore (`pret: false`), ses plugins n'ont rien pu
   * dire. À ne pas confondre avec une liste vide : aucun plugin branché.
   */
  modules: ModuleRecu[] | null;
  /**
   * Temps écoulé depuis que le serveur a relevé ces modules. RebornConsole
   * envoie depuis un fil à part : si le jeu se fige, ses échanges continuent
   * avec le dernier relevé, qui vieillit.
   */
  ageMs: number;
  resultats: ResultatCommande[];
}

export interface OrdrePont {
  id: string;
  module: string;
  action: string;
  donnees: object;
  acteur: string;
  /** Millisecondes Unix, à l'heure de l'API. */
  expireA: number;
}

export interface ReponsePont {
  version: number;
  /** Modules que quelqu'un regarde ; `empreinte` : celle du détail que l'API possède. */
  suivis: Array<{ module: string; empreinte: string | null }>;
  ordres: OrdrePont[];
}

/** Null : pas de pont, ou un pont que cette API ne sait pas lire. */
export function lirePont(brut: unknown): PontRecu | null {
  if (!estObjet(brut) || brut.version !== VERSION_PONT) return null;
  const pret = brut.pret !== false;
  if (pret && !Array.isArray(brut.modules)) return null;
  const resultats = Array.isArray(brut.resultats)
    ? (brut.resultats as unknown[])
    : [];
  return {
    modules: pret ? lireModules(brut.modules as unknown[]) : null,
    ageMs: Math.min(Math.max(nombre(brut.ageMs) ?? 0, 0), AGE_MAX_MS),
    resultats: resultats
      .slice(0, RESULTATS_MAX)
      .map((r) => (estObjet(r) ? lireResultat(r) : null))
      .filter((r) => r !== null),
  };
}

function lireModules(brut: unknown[]): ModuleRecu[] {
  const modules = new Map<string, ModuleRecu>();
  for (const m of brut) {
    const lu = lireModule(m);
    if (lu && !modules.has(lu.module)) modules.set(lu.module, lu);
    if (modules.size === MODULES_MAX) break;
  }
  return [...modules.values()];
}

function lireModule(brut: unknown): ModuleRecu | null {
  if (!estObjet(brut)) return null;
  if (typeof brut.module !== 'string' || !NOM_MODULE.test(brut.module)) {
    return null;
  }
  const empreinte = texte(brut.empreinte, 64) || null;
  return {
    module: brut.module,
    version: texte(brut.version, 32) || null,
    empreinte,
    etat: objetBorne(brut.etat, ETAT_OCTETS_MAX),
    // Sans empreinte, impossible de dire au serveur qu'on l'a reçu.
    detail: empreinte ? objetBorne(brut.detail, DETAIL_OCTETS_MAX) : null,
  };
}

function objetBorne(brut: unknown, max: number): Brut | null {
  if (!estObjet(brut)) return null;
  return octets(brut) <= max ? brut : null;
}

/** Taille d'un objet une fois écrit en JSON. */
export const octets = (objet: object) =>
  Buffer.byteLength(JSON.stringify(objet), 'utf8');

// ──────────────────────────── Lire un état ou un détail ────────────────────────────

/** Une liste, dont chaque élément illisible est écarté seul. */
export function liste<T>(v: unknown, lire: (o: Brut) => T | null): T[] {
  if (!Array.isArray(v)) return [];
  return (v as unknown[])
    .map((e) => (estObjet(e) ? lire(e) : null))
    .filter((e) => e !== null);
}

export const objet = (v: unknown): Brut => (estObjet(v) ? v : {});
