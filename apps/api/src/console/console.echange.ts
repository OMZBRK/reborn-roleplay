import type { ReponsePont } from '../pont/pont.echange';
import { masquer } from './console.masque';

/**
 * Contrat de `POST /v1/game/console/echange` (PANEL_V3 §6.1, protocole 1 ; objet
 * `pont` : CREATURES.md §4 et pont/pont.echange.ts) :
 * types et lecture tolérante de ce que le serveur de jeu envoie. Une ligne ou
 * un chiffre illisible est écarté seul : la console sert surtout quand quelque
 * chose va mal, elle ne doit pas se couper pour un champ manquant.
 */

export const PROTOCOLE = 1;
export const LIGNES_PAR_ENVOI = 200;
export const LIGNE_LONGUEUR_MAX = 2_000;
const DETAIL_LONGUEUR_MAX = 500;

/** État du serveur ; null : le serveur ne l'a pas donné. */
export interface EtatServeur {
  tps: number | null;
  mspt: number | null;
  joueurs: number | null;
  joueursMax: number | null;
  memoireMo: number | null;
  memoireMaxMo: number | null;
  version: string | null;
  /** Démarrage du serveur, en millisecondes Unix. */
  demarreA: number | null;
}

export interface LigneConsole {
  /** Numéro de la ligne, croissant depuis le démarrage du serveur. */
  n: number;
  /** Millisecondes Unix. */
  t: number;
  niveau: string;
  source: string;
  texte: string;
}

/** Issue rendue par le plugin. */
export const ISSUES_PLUGIN = [
  'faite',
  'refusee',
  'inconnue',
  'mal_ecrite',
  'erreur',
] as const;
export type IssuePlugin = (typeof ISSUES_PLUGIN)[number];

/**
 * Où en est une commande ou un ordre du pont. `expiree` : jamais parti.
 * `sans_reponse` : remis au serveur, qui n'a rien rendu (normal pour `stop`), ou
 * API redémarrée entre-temps.
 */
export type EtatCommande =
  | 'attente'
  | 'remise'
  | IssuePlugin
  | 'expiree'
  | 'sans_reponse';

export interface ResultatCommande {
  id: string;
  etat: IssuePlugin;
  detail: string | null;
}

export interface ReponseEchange {
  commandes: Array<{
    id: string;
    commande: string;
    acteur: string;
    /**
     * Envoyée par le propriétaire. Sans lui, le plugin refuse de son côté ce qui
     * cache une autre commande (ReglesCommande.java).
     */
    proprietaire: boolean;
    expireA: number;
  }>;
  /** Heure de l'API : le serveur en tire le temps qui reste, sans se fier à son horloge. */
  maintenant: number;
  ecoute: boolean;
  depuis: number;
  prochainMs: number;
  /** Toujours là : RebornConsole n'envoie le sien que s'il l'a vu dans la réponse d'avant. */
  pont: ReponsePont;
}

/** Objet JSON reçu, dont rien n'est encore vérifié. */
export type Brut = Record<string, unknown>;

export const estObjet = (v: unknown): v is Brut =>
  typeof v === 'object' && v !== null && !Array.isArray(v);

export const nombre = (v: unknown): number | null =>
  typeof v === 'number' && Number.isFinite(v) ? v : null;

/**
 * Texte sans couleur ANSI ni caractère de contrôle, tabulation et saut de ligne
 * gardés. Une moitié de caractère (coupe au milieu d'un emoji) est retirée :
 * Postgres la refuserait au journal.
 */
export function texte(v: unknown, max: number): string {
  if (typeof v !== 'string') return '';
  return (
    v
      .slice(0, max)
      // eslint-disable-next-line no-control-regex
      .replace(/\u001b\[[0-9;]*m/g, '')
      // eslint-disable-next-line no-control-regex
      .replace(/[\u0000-\u0008\u000b-\u001f\u007f\p{Cs}]/gu, '')
  );
}

export function lireEtat(brut: Brut): EtatServeur {
  return {
    tps: nombre(brut.tps),
    mspt: nombre(brut.mspt),
    joueurs: nombre(brut.joueurs),
    joueursMax: nombre(brut.joueursMax),
    memoireMo: nombre(brut.memoireMo),
    memoireMaxMo: nombre(brut.memoireMaxMo),
    version: texte(brut.version, 100) || null,
    demarreA: nombre(brut.demarreA),
  };
}

/** Ligne masquée, null si elle n'a pas de numéro ou de texte. */
export function lireLigne(brut: Brut): LigneConsole | null {
  if (!Number.isSafeInteger(brut.n) || typeof brut.texte !== 'string') {
    return null;
  }
  return {
    n: brut.n as number,
    t: nombre(brut.t) ?? Date.now(),
    niveau: texte(brut.niveau, 16) || 'INFO',
    source: texte(brut.source, 64),
    texte: masquer(texte(brut.texte, LIGNE_LONGUEUR_MAX)),
  };
}

export function lireResultat(brut: Brut): ResultatCommande | null {
  const etat = ISSUES_PLUGIN.find((i) => i === brut.etat);
  if (typeof brut.id !== 'string' || !etat) return null;
  const detail = masquer(texte(brut.detail, DETAIL_LONGUEUR_MAX));
  return { id: brut.id, etat, detail: detail || null };
}
