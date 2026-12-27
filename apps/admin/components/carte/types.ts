import type { ReponseDetail, ReponsePont } from '@/components/pont/types';
import type { NomIcone } from '@/components/ui/Icone';
import { duree } from '@/lib/format';
import type { Repere } from './moteur';

/** Réponses de /v1/admin/carte, /v1/admin/meteo et /v1/admin/lumieres. Dates en millisecondes Unix. */

// ──────────────────────────── Carte ────────────────────────────

export interface Tuile {
  x: number;
  z: number;
  /** Change avec le dessin. */
  v: string;
}

export interface MondeCarte {
  nom: string;
  /** Faux : un monde à plafond ne se voit pas du ciel. */
  dessinable: boolean;
  /** Faux : le serveur ne l'annonce pas, sa carte seule reste. */
  charge: boolean;
  /** Adresse d'une image, avec `{x}`, `{z}` et `{v}` à remplacer. */
  adresse: string;
  /** null dans une réponse : rien n'a changé (`garderTuiles` remet les siennes). */
  tuiles: Tuile[] | null;
}

export interface JoueurCarte {
  uuid: string;
  pseudo: string;
  monde: string;
  x: number;
  y: number;
  z: number;
}

export interface VueCarte extends ReponsePont {
  mondes: MondeCarte[];
  joueurs: JoueurCarte[];
  /** Dessin en cours, compté en terrains de 16 × 16 blocs. */
  travail: { monde: string; fait: number; total: number } | null;
  /** Images que le jeu doit encore envoyer. */
  attente: number;
  limites: { rayonMin: number; rayonMax: number };
}

export function garderTuiles(avant: VueCarte | null, r: VueCarte): VueCarte {
  return {
    ...r,
    mondes: r.mondes.map((m) => ({
      ...m,
      tuiles: m.tuiles ?? avant?.mondes.find((a) => a.nom === m.nom)?.tuiles ?? [],
    })),
  };
}

/** Un clic sur la carte : un endroit du monde affiché, ou la tête d'un joueur. */
export type Clic = { type: 'endroit'; x: number; z: number } | { type: 'joueur'; uuid: string };

// ──────────────────────────── Météo ────────────────────────────

export type TypeMeteo = 'pluie' | 'sable' | 'brume' | 'blizzard' | 'tempetesable' | 'clair';

export interface Temps {
  type: TypeMeteo;
  intensite: number;
  /** null : sans fin. */
  finA: number | null;
}

export interface Zone extends Temps {
  id: number;
  nom: string | null;
  monde: string;
  x: number;
  z: number;
  rayon: number;
  source: 'panel' | 'jeu';
  auteur: string;
}

export interface DetailMeteo {
  limites: { zones: number; rayonMin: number; rayonMax: number };
  /** Jamais « clair ». */
  types: Array<{ id: TypeMeteo; nom: string; visibilite: boolean }>;
  zones: Zone[];
  globale: Temps;
  /** `meteo` null : ce monde suit la météo du serveur. */
  mondes: Array<{ nom: string; meteo: Temps | null }>;
}

export type VueMeteo = ReponseDetail<{ total: number }, DetailMeteo>;

export const METEOS: Record<TypeMeteo, { nom: string; icone: NomIcone; couleur: string }> = {
  clair: { nom: 'Beau temps', icone: 'sun', couleur: '--color-gold' },
  pluie: { nom: 'Pluie', icone: 'cloud-rain', couleur: '--color-data-1' },
  sable: { nom: 'Vent de sable', icone: 'wind', couleur: '--color-data-6' },
  brume: { nom: 'Brume', icone: 'cloud-fog', couleur: '--color-fg-2' },
  blizzard: { nom: 'Blizzard', icone: 'snowflake', couleur: '--color-famille-technique' },
  tempetesable: { nom: 'Tempête de sable', icone: 'tornado', couleur: '--color-data-2' },
};

/** Même courbe que le jeu : 6 blocs à 100 %, 12 à 75 %, 48 à 25 %. */
export const visibilite = (intensite: number) => Math.round(6 * 2 ** (4 * (1 - intensite / 100)));

/** « encore 25 min », « sans fin ». */
export const resteDe = (finA: number | null) =>
  finA === null ? 'sans fin' : `encore ${duree(Math.max(60_000, finA - Date.now() + 30_000))}`;

/** « Pluie 55 %, encore 12 min », « Beau temps ». */
export const direTemps = ({ type, intensite, finA }: Temps) =>
  [METEOS[type].nom + (type === 'clair' ? '' : ` ${intensite} %`), type === 'clair' && finA === null ? '' : resteDe(finA)]
    .filter(Boolean)
    .join(', ');

export const nomZone = (z: Pick<Zone, 'id' | 'nom'>) => z.nom ?? `Zone n°${z.id}`;

// ──────────────────────────── Lumières ────────────────────────────

export interface Lumiere {
  id: number;
  nom: string | null;
  monde: string;
  x: number;
  y: number;
  z: number;
  niveau: number;
  allumee: boolean;
  auteur: string;
  poseeA: number;
}

export interface DetailLumieres {
  limites: { total: number; niveauMax: number; hauteurMax: number };
  lumieres: Lumiere[];
}

export type VueLumieres = ReponseDetail<{ total: number; allumees: number }, DetailLumieres>;

export const nomLumiere = (l: Pick<Lumiere, 'id' | 'nom'>) => l.nom ?? `Lumière n°${l.id}`;

// ──────────────────────────── Repères sur la carte ────────────────────────────

/** Couleur des lumières. */
const CHAUD = '--color-gold-hover';

export const repereZone = (z: Pick<Zone, 'x' | 'z' | 'rayon' | 'type' | 'nom'> & { id?: number }): Repere => ({
  cle: z.id === undefined ? '' : `zone:${z.id}`,
  genre: 'zone',
  x: z.x,
  z: z.z,
  rayon: z.rayon,
  nom: z.nom,
  icone: METEOS[z.type].icone,
  couleur: METEOS[z.type].couleur,
});

export const repereLumiere = (
  l: Pick<Lumiere, 'x' | 'z' | 'niveau' | 'nom'> & { id?: number; allumee?: boolean },
): Repere => ({
  cle: l.id === undefined ? '' : `lumiere:${l.id}`,
  genre: 'lumiere',
  x: l.x,
  z: l.z,
  // Le niveau d'une lumière est aussi sa portée, en blocs.
  rayon: l.allumee === false ? 0 : l.niveau,
  nom: l.nom,
  couleur: CHAUD,
  eteint: l.allumee === false,
});

export const repereCreature = (x: number, z: number): Repere => ({
  cle: '',
  genre: 'creature',
  x,
  z,
  rayon: 0,
  nom: null,
  icone: 'paw-print',
  couleur: '--color-gold',
});
