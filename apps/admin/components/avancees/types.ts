import type { FichierEnvoye, Personne } from '@/components/transferts/types';
import type { NomIcone } from '@/components/ui/Icone';
import { duree } from '@/lib/format';

/** Réponses de /v1/admin/avancees (apps/api/src/avancees). Dates ISO. */

export interface Realisation {
  id: string;
  titre: string;
  creeLe: string;
  /** Adresse signée ; elle reste quand les fichiers s'effacent. */
  miniature: string | null;
  /** Vide quand l'envoi n'est plus disponible, `envoiId` et `expireLe` à null. */
  fichiers: Array<Pick<FichierEnvoye, 'id' | 'nom' | 'taille'>>;
  envoiId: string | null;
  expireLe: string | null;
}

export type Membre = Personne & {
  /** Vide : rien en cours. */
  texte: string;
  depuis: string | null;
  /** Les dernières ; une de plus que `RECENTES` quand il en reste d'autres. */
  realisations: Realisation[];
};

export interface LimitesAvancees {
  texteMax: number;
  titreMax: number;
  miniatureMax: number;
  parMembre: number;
}

export interface Avancees {
  moi: Membre;
  /** Sans moi : les textes récents d'abord. */
  equipe: Membre[];
  limites: LimitesAvancees;
}

export const CLE_AVANCEES = ['admin', 'avancees'] as const;

/** Réalisations montrées sur la carte d'un membre ; les autres se lisent à part. */
export const RECENTES = 4;

const JOUR = 24 * 3_600_000;

/** « depuis 3 j », sans les heures ; au bout de deux semaines, le texte est sans doute dépassé. */
export function anciennete(depuis: string, maintenant: number): { texte: string; vieux: boolean } {
  const ms = Math.max(0, maintenant - Date.parse(depuis));
  return { texte: `depuis ${duree(ms < JOUR ? ms : ms - (ms % JOUR))}`, vieux: ms > 14 * JOUR };
}

/** Sans miniature : le genre du premier fichier. */
export function iconeDe({ fichiers }: Realisation): NomIcone {
  const ext = /\.([^.]+)$/.exec(fichiers[0]?.nom ?? '')?.[1]?.toLowerCase() ?? '';
  if (/^(bbmodel|obj|mtl|gltf|glb|fbx|blend|emotecraft)$/.test(ext)) return 'box';
  if (/^(schem|litematic|nbt)$/.test(ext)) return 'landmark';
  if (/^(ogg|wav|mp3)$/.test(ext)) return 'headphones';
  if (/^(jar|json|mcmeta|yml|yaml)$/.test(ext)) return 'code-xml';
  if (ext === 'zip') return 'folder';
  return 'file-text';
}
