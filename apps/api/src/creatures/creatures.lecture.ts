import { estObjet, nombre, texte, type Brut } from '../console/console.echange';
import { masquer } from '../console/console.masque';
import { NOM_MONDE_MAX } from './creatures.regles';

/**
 * État et détail du module `creatures` (docs/technique/CREATURES.md §4.4 et
 * §4.5), lus champ par champ : la page et les contrôles reçoivent toujours la
 * forme du contrat, quoi qu'envoie le serveur de jeu.
 */

export interface EtatCreatures {
  pause: boolean;
  versionRegles: number;
  presentes: { auto: number; staff: number };
  especes: Array<{ id: string; auto: number; staff: number }>;
  joueurs: Array<{
    uuid: string;
    pseudo: string;
    monde: string;
    autour: number;
  }>;
  alerte: string | null;
}

export type Habitat = 'surface' | 'souterrain';

export interface Apparition {
  espece: string;
  quantite: number;
  habitat: Habitat;
  groupeMin: number;
  groupeMax: number;
  repeuplementMin: number;
}

export interface GroupeRegles {
  id: string;
  apparitions: Apparition[];
}

export interface Zone {
  nom: string;
  monde: string;
  x1: number;
  z1: number;
  x2: number;
  z2: number;
}

export interface Plafonds {
  joueur: number;
  serveur: number;
}

export interface Regles {
  version: number;
  modifieA: number;
  modifiePar: string;
  plafonds: Plafonds;
  mondes: string[];
  zonesInterdites: Zone[];
  groupes: GroupeRegles[];
}

export interface Espece {
  id: string;
  nom: string;
  pluriel: string;
  feminin: boolean;
  caractere: string;
  vie: number;
  degats: number;
  /** Phrase si son fichier est en panne : elle ne peut pas être posée. */
  probleme: string | null;
}

export interface DetailCreatures {
  regles: Regles;
  catalogue: {
    especes: Espece[];
    groupes: Array<{ id: string; nom: string }>;
    mondes: string[];
  };
  limites: { parOrdre: number; staff: number };
}

const JOUEURS_MAX = 200;

/** Une liste, dont chaque élément illisible est écarté seul. */
function liste<T>(v: unknown, lire: (o: Brut) => T | null): T[] {
  if (!Array.isArray(v)) return [];
  return (v as unknown[])
    .map((e) => (estObjet(e) ? lire(e) : null))
    .filter((e) => e !== null);
}

const noms = (v: unknown): string[] =>
  Array.isArray(v)
    ? (v as unknown[])
        .map((e) => texte(e, NOM_MONDE_MAX))
        .filter((e) => e !== '')
    : [];

const phrase = (v: unknown): string | null => masquer(texte(v, 300)) || null;

const objet = (v: unknown): Brut => (estObjet(v) ? v : {});

export function lireEtatCreatures(brut: Brut | null): EtatCreatures | null {
  if (!brut) return null;
  const presentes = objet(brut.presentes);
  return {
    // Dans le doute, en pause : la page propose alors de relancer.
    pause: brut.pause !== false,
    versionRegles: nombre(brut.versionRegles) ?? 0,
    presentes: {
      auto: nombre(presentes.auto) ?? 0,
      staff: nombre(presentes.staff) ?? 0,
    },
    especes: liste(brut.especes, (e) => {
      const id = texte(e.id, 32);
      return id
        ? { id, auto: nombre(e.auto) ?? 0, staff: nombre(e.staff) ?? 0 }
        : null;
    }),
    joueurs: liste(brut.joueurs, (j) => {
      const uuid = texte(j.uuid, 36);
      const pseudo = texte(j.pseudo, 32);
      return uuid && pseudo
        ? {
            uuid,
            pseudo,
            monde: texte(j.monde, NOM_MONDE_MAX),
            autour: nombre(j.autour) ?? 0,
          }
        : null;
    }).slice(0, JOUEURS_MAX),
    alerte: phrase(brut.alerte),
  };
}

/**
 * Null si les réglages manquent ou n'ont pas de version : les montrer vides
 * ferait effacer les vrais au prochain enregistrement.
 */
export function lireDetailCreatures(brut: Brut | null): DetailCreatures | null {
  const regles = objet(brut?.regles);
  const version = nombre(regles.version);
  if (!brut || version === null || !Array.isArray(regles.groupes)) return null;
  const plafonds = objet(regles.plafonds);
  const catalogue = objet(brut.catalogue);
  const limites = objet(brut.limites);
  return {
    regles: {
      version,
      modifieA: nombre(regles.modifieA) ?? 0,
      modifiePar: texte(regles.modifiePar, 40),
      plafonds: {
        joueur: nombre(plafonds.joueur) ?? 0,
        serveur: nombre(plafonds.serveur) ?? 0,
      },
      mondes: noms(regles.mondes),
      zonesInterdites: liste(regles.zonesInterdites, lireZone),
      groupes: liste(regles.groupes, (g) => {
        const id = texte(g.id, 32);
        return id
          ? { id, apparitions: liste(g.apparitions, lireApparition) }
          : null;
      }),
    },
    catalogue: {
      especes: liste(catalogue.especes, lireEspece),
      groupes: liste(catalogue.groupes, (g) => {
        const id = texte(g.id, 32);
        return id ? { id, nom: texte(g.nom, 40) || id } : null;
      }),
      mondes: noms(catalogue.mondes),
    },
    limites: {
      parOrdre: nombre(limites.parOrdre) ?? 8,
      staff: nombre(limites.staff) ?? 16,
    },
  };
}

function lireZone(z: Brut): Zone | null {
  const [x1, z1, x2, z2] = [z.x1, z.z1, z.x2, z.z2].map(nombre);
  if (x1 === null || z1 === null || x2 === null || z2 === null) return null;
  return {
    nom: texte(z.nom, 40),
    monde: texte(z.monde, NOM_MONDE_MAX),
    x1,
    z1,
    x2,
    z2,
  };
}

function lireApparition(a: Brut): Apparition | null {
  const espece = texte(a.espece, 32);
  const quantite = nombre(a.quantite);
  if (!espece || quantite === null) return null;
  const groupeMin = nombre(a.groupeMin) ?? 1;
  return {
    espece,
    quantite,
    habitat: a.habitat === 'souterrain' ? 'souterrain' : 'surface',
    groupeMin,
    groupeMax: nombre(a.groupeMax) ?? groupeMin,
    repeuplementMin: nombre(a.repeuplementMin) ?? 10,
  };
}

function lireEspece(e: Brut): Espece | null {
  const id = texte(e.id, 32);
  if (!id) return null;
  const nom = texte(e.nom, 40) || id;
  return {
    id,
    nom,
    pluriel: texte(e.pluriel, 40) || nom,
    feminin: e.feminin === true,
    caractere: texte(e.caractere, 16),
    vie: nombre(e.vie) ?? 0,
    degats: nombre(e.degats) ?? 0,
    probleme: phrase(e.probleme),
  };
}
