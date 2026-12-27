import { nombre, texte, type Brut } from '../console/console.echange';
import { liste, NOM_MONDE_MAX, objet } from '../pont/pont.echange';
import type { ModulePont } from '../pont/pont.service';

/** Module `lumieres` de ShinobiCore (LumieresPanel.java) : état et détail, lus champ par champ. */

export const MODULE_LUMIERES: ModulePont = {
  nom: 'lumieres',
  titre: 'Lumières',
  actions: ['poser', 'modifier', 'allumer', 'retirer', 'verifier'],
};

export interface EtatLumieres {
  total: number;
  allumees: number;
}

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

export function lireEtatLumieres(brut: Brut | null): EtatLumieres | null {
  return (
    brut && {
      total: nombre(brut.total) ?? 0,
      allumees: nombre(brut.allumees) ?? 0,
    }
  );
}

export function lireDetailLumieres(brut: Brut | null): DetailLumieres | null {
  if (!brut) return null;
  const limites = objet(brut.limites);
  return {
    limites: {
      total: nombre(limites.total) ?? 200,
      niveauMax: nombre(limites.niveauMax) ?? 15,
      hauteurMax: nombre(limites.hauteurMax) ?? 32,
    },
    lumieres: liste(brut.lumieres, (l) => {
      const [id, x, y, z] = [l.id, l.x, l.y, l.z].map(nombre);
      if (id === null || x === null || y === null || z === null) return null;
      return {
        id,
        nom: texte(l.nom, 32) || null,
        monde: texte(l.monde, NOM_MONDE_MAX),
        x,
        y,
        z,
        niveau: nombre(l.niveau) ?? 0,
        allumee: l.allumee === true,
        auteur: texte(l.auteur, 32),
        poseeA: nombre(l.poseeA) ?? 0,
      };
    }),
  };
}
