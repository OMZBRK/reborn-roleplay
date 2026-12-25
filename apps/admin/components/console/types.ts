import { ApiError } from '@/lib/api';
import type { TonBadge } from '@/lib/statuts';

/**
 * Réponses de /v1/admin/console (docs/technique/CONSOLE_SERVEUR.md §2). Dates
 * en millisecondes Unix.
 */

/** Dernier état connu du serveur ; chaque champ peut manquer. */
export interface EtatJeu {
  tps: number | null;
  mspt: number | null;
  joueurs: number | null;
  joueursMax: number | null;
  memoireMo: number | null;
  memoireMaxMo: number | null;
  version: string | null;
  demarreA: number | null;
}

export interface Presence {
  enLigne: boolean;
  /** null : jamais vu depuis le démarrage de l'API. */
  derniereNouvelle: number | null;
  etat: EtatJeu | null;
}

/** Commande proposée au grade ; `argument` null : elle part telle quelle. */
export interface CommandeProposee {
  commande: string;
  aide: string;
  argument: string | null;
}

export interface ServeurConsole extends Presence {
  id: string;
  commandes: CommandeProposee[];
}

/** Pourquoi cette session ne peut rien envoyer : double authentification jamais activée, ou session ouverte sans code. */
export type RaisonDoubleAuth = 'a_activer' | 'a_refaire';

export interface ListeServeurs {
  peutExecuter: boolean;
  raison: RaisonDoubleAuth | null;
  serveurs: ServeurConsole[];
}

export interface LigneBrute {
  n: number;
  t: number;
  niveau: string;
  source: string;
  texte: string;
}

export interface ReponseLignes extends Presence {
  session: string | null;
  lignes: LigneBrute[];
}

export type EtatCommande =
  | 'attente'
  | 'remise'
  | 'faite'
  | 'refusee'
  | 'inconnue'
  | 'mal_ecrite'
  | 'erreur'
  | 'expiree'
  | 'sans_reponse';

export interface CommandeEnvoyee {
  id: string;
  commande: string;
  acteur: string;
  t: number;
  etat: EtatCommande;
  detail: string | null;
}

export const ISSUES: Record<EtatCommande, { label: string; ton: TonBadge }> = {
  attente: { label: 'En attente', ton: 'vide' },
  remise: { label: 'Reçue par le serveur', ton: 'info' },
  faite: { label: 'Faite', ton: 'succes' },
  refusee: { label: 'Refusée par le serveur', ton: 'danger' },
  inconnue: { label: 'Commande inconnue', ton: 'attention' },
  mal_ecrite: { label: 'Mal écrite', ton: 'attention' },
  erreur: { label: 'Erreur du serveur', ton: 'danger' },
  expiree: { label: 'Expirée, pas envoyée', ton: 'attention' },
  sans_reponse: { label: 'Sans réponse', ton: 'neutre' },
};

/** Issue en une ligne ; « Commande inconnue » se suffit, le détail la répète. */
export function direIssue(c: CommandeEnvoyee): string {
  const detail = c.etat === 'inconnue' ? null : c.detail;
  return [ISSUES[c.etat].label, detail].filter(Boolean).join(' : ');
}

export function enCours(etat: EtatCommande): boolean {
  return etat === 'attente' || etat === 'remise';
}

/** Code d'un refus de l'API (« CONFIRMATION_REQUISE », « DOUBLE_AUTH_REQUISE »…). */
export function codeRefus(e: unknown): string | null {
  if (!(e instanceof ApiError)) return null;
  const code = (e.body as { code?: unknown } | null | undefined)?.code;
  return typeof code === 'string' ? code : null;
}

/** Nom court pour le sélecteur ; ailleurs, `libelleServeur`. */
export function nomCourt(id: string): string {
  return id.charAt(0).toUpperCase() + id.slice(1);
}
