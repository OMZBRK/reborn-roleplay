import type { ReponseDetail } from '@/components/pont/types';
import { nombre } from '@/lib/format';

/**
 * Réponses de /v1/admin/creatures (docs/technique/CREATURES.md §4 et §5). Dates
 * en millisecondes Unix.
 */

/** État léger (§4.4), relu chaque seconde. */
export interface EtatFaune {
  pause: boolean;
  versionRegles: number;
  presentes: { auto: number; staff: number };
  especes: Array<{ id: string; auto: number; staff: number }>;
  /** Vide si le grade ne pose pas de créature. */
  joueurs: JoueurPresent[];
  alerte: string | null;
}

export interface JoueurPresent {
  uuid: string;
  pseudo: string;
  monde: string;
  /** Créatures à moins de 64 blocs. */
  autour: number;
}

export type Habitat = 'surface' | 'souterrain';

export interface Apparition {
  espece: string;
  /** Groupes d'animaux par zone de 64 × 64 blocs. */
  quantite: number;
  habitat: Habitat;
  groupeMin: number;
  groupeMax: number;
  repeuplementMin: number;
}

export interface ZoneInterdite {
  nom: string;
  monde: string;
  x1: number;
  z1: number;
  x2: number;
  z2: number;
}

export interface Regles {
  version: number;
  modifieA: number;
  modifiePar: string;
  plafonds: { joueur: number; serveur: number };
  mondes: string[];
  zonesInterdites: ZoneInterdite[];
  /** Seulement les groupes qui ont une apparition. */
  groupes: Array<{ id: string; apparitions: Apparition[] }>;
}

export interface Espece {
  id: string;
  nom: string;
  pluriel: string;
  feminin: boolean;
  caractere: string;
  vie: number;
  degats: number;
  /** Fichier de réglages abîmé : elle ne peut pas apparaître. */
  probleme: string | null;
}

export interface Catalogue {
  especes: Espece[];
  groupes: Array<{ id: string; nom: string }>;
  mondes: string[];
}

/** Réglages et catalogue (§4.5), renvoyés seulement quand ils changent. */
export interface Detail {
  regles: Regles;
  catalogue: Catalogue;
  limites: { parOrdre: number; staff: number };
}

export type ActionOrdre = 'apparaitre' | 'retirer' | 'pause' | 'plafonds' | 'mondes' | 'regles';

export type ReponseServeur = ReponseDetail<EtatFaune, Detail>;

/** Où faire apparaître (§4.6). */
export type Lieu =
  | { type: 'joueur'; uuid: string; distance: number }
  | { type: 'endroit'; monde: string; x: number; y: number | null; z: number };

export type Origine = 'toutes' | 'auto' | 'staff';

/** « loup_blanc » → « Loup blanc », pour une espèce que le catalogue ne connaît plus. */
export function nomEspece(id: string, especes: readonly Espece[] = []): string {
  const connue = especes.find((e) => e.id === id);
  if (connue) return connue.nom;
  const mots = id.replace(/_/g, ' ').trim();
  return mots.charAt(0).toUpperCase() + mots.slice(1);
}

const minuscule = (s: string) => s.charAt(0).toLowerCase() + s.slice(1);

/** « 1 loup blanc », « 3 loups blancs ». */
export function compter(n: number, espece: Espece): string {
  return `${nombre(n)} ${minuscule(n > 1 ? espece.pluriel : espece.nom)}`;
}

/** « 1 créature », « 14 créatures ». */
export const compterToutes = (n: number) => `${nombre(n)} créature${n > 1 ? 's' : ''}`;

const CARACTERES: Record<string, string> = {
  passif: 'Passif',
  neutre: 'Se défend',
  agressif: 'Attaque à vue',
};
export const libelleCaractere = (c: string) => CARACTERES[c] ?? c;
