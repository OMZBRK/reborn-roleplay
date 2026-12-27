import type { Role } from '@/lib/types';

/** Réponses de /v1/admin/transferts (apps/api/src/transferts). Dates ISO. */

export interface Personne {
  id: string;
  pseudo: string;
  uuid: string | null;
  grade: Role;
}

/** Quelqu'un à qui envoyer ; `discord` : il recevra un message privé. */
export type Contact = Personne & { discord: boolean };

export interface FichierEnvoye {
  id: string;
  nom: string;
  taille: number;
  sha256: string | null;
}

export interface Envoi {
  id: string;
  etat: 'PREPARATION' | 'DISPONIBLE' | 'EFFACE';
  /** Pourquoi les fichiers ne sont plus là. */
  fin: 'RECUPERE' | 'EXPIRE' | 'RETIRE' | 'ABANDONNE' | null;
  message: string | null;
  /** Envoyé à toute l'équipe : rien à confirmer. */
  equipe: boolean;
  envoyeLe: string | null;
  expireLe: string | null;
  effaceLe: string | null;
  expediteur: Personne;
  fichiers: FichierEnvoye[];
  /** `telechargeLe` : a téléchargé chaque fichier. `actif` faux : a quitté l'équipe, rien n'attend plus sa confirmation. */
  destinataires: Array<Personne & { actif: boolean; telechargeLe: string | null; confirmeLe: string | null }>;
  /** null si je ne suis pas destinataire. */
  moi: { telecharges: string[]; confirmeLe: string | null } | null;
}

export interface Limites {
  fichierMax: number;
  envoiMax: number;
  fichiersMax: number;
  destinatairesMax: number;
  messageMax: number;
  jours: number;
  personneMax: number;
  extensions: string[];
  jarAvecDoubleAuth: boolean;
}

export interface Transferts {
  limites: Limites;
  /** Place prise par mes envois en cours. */
  utilise: number;
  recus: Envoi[];
  envoyes: Envoi[];
  /** Avec `transferts.gerer` seulement. */
  autres?: Envoi[];
  total?: { utilise: number; max: number };
}

export type Onglet = 'recus' | 'envoyes' | 'tous';

export const CLE_TRANSFERTS = ['admin', 'transferts'] as const;

export const poids = (fichiers: ReadonlyArray<{ taille: number } | File>) =>
  fichiers.reduce((n, f) => n + ('taille' in f ? f.taille : f.size), 0);

export const FINS: Record<NonNullable<Envoi['fin']>, string> = {
  RECUPERE: 'Récupéré',
  EXPIRE: 'Expiré',
  RETIRE: 'Retiré',
  ABANDONNE: 'Jamais envoyé',
};

export const estJar = (nom: string) => /\.jar$/i.test(nom);

const LISTE = new Intl.ListFormat('fr-FR');
/** « Mokuren, Encre et Sekko ». */
export const nommer = (personnes: ReadonlyArray<{ pseudo: string }>) =>
  LISTE.format(personnes.map((p) => p.pseudo));
