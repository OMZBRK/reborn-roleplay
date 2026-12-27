import { readdirSync } from 'node:fs';
import { join } from 'node:path';
import {
  GUARDS_METADATA,
  METHOD_METADATA,
  PATH_METADATA,
} from '@nestjs/common/constants';
import { CAPACITES_KEY } from './capacite.decorator';
import { JwtAuthGuard } from './jwt-auth.guard';
import { RolesGuard } from './roles.guard';

// Chaque route de `/v1/admin/*` exige une capacité (PANEL_V3 §7). Le test lit
// TOUS les contrôleurs du dossier `src` : une route ajoutée sans garde le fait
// échouer, sans qu'il faille l'inscrire ici.

/** Routes d'admin sans jeton, chacune avec sa raison. */
const SANS_CAPACITE = new Set([
  // Miniature d'une réalisation : même URL signée que ci-dessous.
  'MiniaturesPublicController.lire',
  // Tuile de la carte : URL signée (HMAC, 1 à 2 jours), même raison.
  'TuilesPublicController.lire',
  // Image d'une annonce : URL signée (HMAC, 1 h), une balise <img> n'envoie pas de jeton.
  'StaffMediaPublicController.read',
]);

type Classe = { name: string; prototype: Record<string, unknown> };

const SRC = join(__dirname, '..');

function controleurs(): Classe[] {
  return readdirSync(SRC, { recursive: true, encoding: 'utf-8' })
    .filter((f) => f.endsWith('.controller.ts'))
    .flatMap((f) =>
      // eslint-disable-next-line @typescript-eslint/no-require-imports
      Object.values(require(join(SRC, f)) as Record<string, unknown>),
    )
    .filter(
      (c): c is Classe =>
        typeof c === 'function' &&
        Reflect.hasMetadata(PATH_METADATA, c as object),
    );
}

function meta<T>(cle: string, ...cibles: object[]): T[] {
  return cibles.flatMap(
    (c) => (Reflect.getMetadata(cle, c) as T[] | undefined) ?? [],
  );
}

/** Méthodes d'un contrôleur, héritées comprises : Nest en fait des routes aussi. */
function methodes(prototype: object): string[] {
  const parent = Object.getPrototypeOf(prototype) as object;
  const siennes = Object.getOwnPropertyNames(prototype);
  return parent === Object.prototype
    ? siennes
    : [...new Set([...siennes, ...methodes(parent)])];
}

/** Routes d'un contrôleur : nom, gardes et capacités (la méthode remplace la classe). */
function routes(classe: Classe) {
  return methodes(classe.prototype)
    .map((nom) => ({ nom, methode: classe.prototype[nom] }))
    .filter(
      (r): r is { nom: string; methode: () => unknown } =>
        typeof r.methode === 'function' &&
        Reflect.hasMetadata(METHOD_METADATA, r.methode),
    )
    .map(({ nom, methode }) => ({
      nom: `${classe.name}.${nom}`,
      gardes: meta<unknown>(GUARDS_METADATA, classe, methode),
      capacites:
        (Reflect.getMetadata(CAPACITES_KEY, methode) as string[] | undefined) ??
        meta<string>(CAPACITES_KEY, classe),
    }));
}

function estAdmin(classe: Classe): boolean {
  const chemins = [
    Reflect.getMetadata(PATH_METADATA, classe),
  ].flat() as string[];
  return chemins.some((c) => /^\/?admin(\/|$)/.test(c));
}

describe('gardes — chaque route du panel exige une capacité', () => {
  const tous = controleurs();
  const admin = tous.filter(estAdmin).flatMap(routes);

  it('les contrôleurs du panel sont bien trouvés', () => {
    expect(tous.length).toBeGreaterThan(20);
    expect(admin.length).toBeGreaterThan(40);
    // Une route héritée (PagePontController) compte comme les autres.
    expect(admin.map((r) => r.nom)).toContain('MeteoController.voir');
  });

  it('/admin/* : jeton, garde de grade et capacité sur chaque route', () => {
    const nues = admin
      .filter(
        (r) =>
          !r.gardes.includes(JwtAuthGuard) ||
          !r.gardes.includes(RolesGuard) ||
          r.capacites.length === 0,
      )
      .map((r) => r.nom);
    expect(nues.sort()).toEqual([...SANS_CAPACITE].sort());
  });

  it('hors /admin : une route sous RolesGuard a toujours une capacité (la garde laisse passer sinon)', () => {
    const nues = tous
      .flatMap(routes)
      .filter((r) => r.gardes.includes(RolesGuard) && r.capacites.length === 0)
      .map((r) => r.nom);
    expect(nues).toEqual([]);
  });
});
