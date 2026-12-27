import { nombre, texte, type Brut } from '../console/console.echange';
import { liste, NOM_MONDE_MAX, objet } from '../pont/pont.echange';
import type { ModulePont } from '../pont/pont.service';

/** Module `meteo` de ShinobiCore (MeteoPanel.java) : état et détail, lus champ par champ. */

export const MODULE_METEO: ModulePont = {
  nom: 'meteo',
  titre: 'Météo',
  actions: ['poser', 'modifier', 'retirer', 'globale', 'monde'],
};

/** Pour les résumés ; ceux de la page viennent du jeu (`types`). */
export const NOMS_METEO = {
  clair: 'clair',
  pluie: 'pluie',
  sable: 'vent de sable',
  brume: 'brume',
  blizzard: 'blizzard',
  tempetesable: 'tempête de sable',
};
export type TypeMeteo = keyof typeof NOMS_METEO;

export interface EtatMeteo {
  /** Nombre de zones. */
  total: number;
  globale: { type: string; intensite: number; resteS: number | null };
}

export interface Temps {
  type: string;
  /** De 0 à 100. */
  intensite: number;
  /** Null : sans fin. */
  finA: number | null;
}

export interface ZoneMeteo extends Temps {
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
  /** Sans « clair ». */
  types: Array<{ id: string; nom: string; visibilite: boolean }>;
  zones: ZoneMeteo[];
  globale: Temps;
  /** `meteo` null : ce monde suit la météo globale. */
  mondes: Array<{ nom: string; meteo: Temps | null }>;
}

const lireTemps = (m: Brut): Temps => ({
  type: texte(m.type, 20) || 'clair',
  intensite: nombre(m.intensite) ?? 0,
  finA: nombre(m.finA),
});

export function lireEtatMeteo(brut: Brut | null): EtatMeteo | null {
  if (!brut) return null;
  const globale = objet(brut.globale);
  const { type, intensite } = lireTemps(globale);
  return {
    total: nombre(brut.total) ?? 0,
    globale: { type, intensite, resteS: nombre(globale.resteS) },
  };
}

export function lireDetailMeteo(brut: Brut | null): DetailMeteo | null {
  if (!brut) return null;
  const limites = objet(brut.limites);
  return {
    limites: {
      zones: nombre(limites.zones) ?? 64,
      rayonMin: nombre(limites.rayonMin) ?? 8,
      rayonMax: nombre(limites.rayonMax) ?? 2_000,
    },
    types: liste(brut.types, (t) => {
      const id = texte(t.id, 20);
      return id
        ? { id, nom: texte(t.nom, 40) || id, visibilite: t.visibilite === true }
        : null;
    }),
    zones: liste(brut.zones, lireZone),
    globale: lireTemps(objet(brut.globale)),
    mondes: liste(brut.mondes, (m) => {
      const nom = texte(m.nom, NOM_MONDE_MAX);
      return nom
        ? { nom, meteo: m.meteo ? lireTemps(objet(m.meteo)) : null }
        : null;
    }),
  };
}

function lireZone(o: Brut): ZoneMeteo | null {
  const [id, x, z, rayon] = [o.id, o.x, o.z, o.rayon].map(nombre);
  if (id === null || x === null || z === null || rayon === null) return null;
  return {
    id,
    nom: texte(o.nom, 32) || null,
    monde: texte(o.monde, NOM_MONDE_MAX),
    x,
    z,
    rayon,
    ...lireTemps(o),
    source: o.source === 'panel' ? 'panel' : 'jeu',
    auteur: texte(o.auteur, 32),
  };
}
