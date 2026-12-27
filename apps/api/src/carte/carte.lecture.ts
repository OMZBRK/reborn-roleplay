import { nombre, texte, type Brut } from '../console/console.echange';
import { liste, NOM_MONDE_MAX, objet } from '../pont/pont.echange';
import type { ModulePont } from '../pont/pont.service';

/** Module `carte` de RebornConsole (docs/technique/CONSOLE_SERVEUR.md) : son état, lu champ par champ. */

export const MODULE_CARTE: ModulePont = {
  nom: 'carte',
  titre: 'Carte',
  actions: ['dessiner', 'arreter'],
};

export const LIMITES = { rayonMin: 64, rayonMax: 1_024 };

export interface JoueurCarte {
  uuid: string;
  pseudo: string;
  monde: string;
  x: number;
  y: number;
  z: number;
}

export interface EtatCarte {
  mondes: Array<{ nom: string; dessinable: boolean }>;
  joueurs: JoueurCarte[];
  /** Dessin en cours, en terrains de 16 × 16 blocs. */
  travail: { monde: string; fait: number; total: number } | null;
  /** Tuiles que le serveur doit encore envoyer. */
  attente: number;
}

export function lireEtatCarte(brut: Brut | null): EtatCarte | null {
  if (!brut) return null;
  const travail = objet(brut.travail);
  const total = nombre(travail.total);
  return {
    mondes: liste(brut.mondes, (m) => {
      const nom = texte(m.nom, NOM_MONDE_MAX);
      return nom ? { nom, dessinable: m.dessinable === true } : null;
    }),
    joueurs: liste(brut.joueurs, (j) => {
      const uuid = texte(j.uuid, 36);
      const pseudo = texte(j.pseudo, 32);
      const [x, y, z] = [j.x, j.y, j.z].map(nombre);
      if (!uuid || !pseudo || x === null || y === null || z === null) {
        return null;
      }
      return { uuid, pseudo, monde: texte(j.monde, NOM_MONDE_MAX), x, y, z };
    }),
    travail: total
      ? {
          monde: texte(travail.monde, NOM_MONDE_MAX),
          fait: nombre(travail.fait) ?? 0,
          total,
        }
      : null,
    attente: nombre(brut.attente) ?? 0,
  };
}

/** « n°12 « Porte nord » » : une zone ou une lumière, avec son nom si le serveur l'a donné. */
export function numero(
  id: number,
  connues: ReadonlyArray<{ id: number; nom: string | null }> = [],
): string {
  const nom = connues.find((c) => c.id === id)?.nom;
  return nom ? `n°${id} « ${nom} »` : `n°${id}`;
}
