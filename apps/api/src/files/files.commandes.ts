import { Role } from '@prisma/client';
import { loadAll } from 'js-yaml';

/**
 * Commandes de console cachées dans un fichier de plugin (PANEL_V3 §5). Un objet
 * Nexo, un sort MagicSpells ou une compétence MythicMobs peut lancer une
 * commande au nom du serveur, sans passer par les règles de la console. Sous le
 * grade administrateur, un .yml de ces plugins ne peut donc pas en GAGNER une.
 * Celles qui étaient déjà dans la version en place ne bloquent rien. MagicSpells
 * n'est plus sur le serveur : ses règles restent, au cas où il y reviendrait.
 *
 * Fonctions pures. Le contrôle lit le YAML (et non le texte) : une commande
 * écrite avec des échappements, une ancre ou une clé à points est vue pareil.
 */

const PLUGINS_SURVEILLES = [
  'plugins/nexo/',
  'plugins/magicspells/',
  'plugins/mythicmobs/',
];

/** Au-delà, un administrateur s'en charge (l'éditeur s'arrête bien avant, files.envoi.ts). */
export const YAML_TAILLE_MAX = 1_000_000;
/** Un vrai fichier de réglages reste sous 20 niveaux. */
const PROFONDEUR_MAX = 100;
/** Caractères parcourus, ancres dépliées : borne une ancre qui se multiplie. */
const PARCOURS_MAX = 5_000_000;
const COMMANDES_MAX = 5_000;

/** Ce grade écrit-il dans ce dossier sans pouvoir y ajouter de commande ? */
export function dossierSurveille(role: Role, chemin: string): boolean {
  if (role === Role.ADMIN || role === Role.OWNER) return false;
  const c = `${chemin.toLowerCase()}/`;
  return PLUGINS_SURVEILLES.some((p) => c.startsWith(p));
}

export const estYaml = (chemin: string) => /\.ya?ml$/i.test(chemin);

/** Le fichier n'a pas pu être contrôlé : illisible, trop gros ou trop imbriqué. */
export class YamlIllisible extends Error {}

interface Commande {
  /** Ce qui la définit ; en retirer une partie n'ajoute rien. */
  elements: string[];
  /** Ce qu'on montre : la ligne telle qu'elle est écrite. */
  extrait: string;
  ligne: number | null;
}

/** Nexo : `[console] …` dans une action. MythicMobs : `command{…}`, `cmd{…}`. */
const MOTIF_COMMANDE = /\[console\]|(?:command|cmd)\w{0,40}\s{0,10}\{/i;
/** MagicSpells : réglages d'ExternalCommandSpell. */
const CLES_SORT = new Set([
  'commandtoexecute',
  'commandtoexecutelater',
  'executeonconsoleinstead',
  'temporaryop',
  'temporarypermissions',
]);

const normaliser = (cle: string) => cle.toLowerCase().replace(/[\s_-]/g, '');
const inactif = (v: unknown) =>
  v === null || v === undefined || v === false || v === '';

function lire(contenu: string): {
  docs: unknown[];
  lignes: Map<string, number>;
} {
  if (contenu.length > YAML_TAILLE_MAX) {
    throw new YamlIllisible('Fichier trop gros pour être contrôlé.');
  }
  /** Première ligne où chaque texte apparaît, pour la nommer dans le refus. */
  const lignes = new Map<string, number>();
  const debuts: number[] = [];
  try {
    const docs = loadAll(contenu, null, {
      // Une clé en double : la dernière compte, comme pour le serveur.
      json: true,
      listener(type, etat) {
        if (type === 'open') {
          if (debuts.push(etat.line) > PROFONDEUR_MAX) {
            throw new YamlIllisible(
              'Fichier trop imbriqué pour être contrôlé.',
            );
          }
          return;
        }
        const debut = debuts.pop() ?? 0;
        const texte: unknown = etat.result;
        if (typeof texte === 'string' && !lignes.has(texte)) {
          lignes.set(texte, debut + 1);
        }
      },
    });
    return { docs, lignes };
  } catch (e) {
    if (e instanceof YamlIllisible) throw e;
    const ligne = (e as { mark?: { line?: number } }).mark?.line;
    throw new YamlIllisible(
      `Ce fichier n’est pas un YAML lisible${
        ligne === undefined ? '' : ` (ligne ${ligne + 1})`
      } : corrige-le avant de l’enregistrer.`,
    );
  }
}

/** Toutes les commandes de console d'un YAML. Lève {@link YamlIllisible}. */
function commandes(contenu: string): Commande[] {
  const { docs, lignes } = lire(contenu);
  const trouvees: Commande[] = [];
  /** Réglages de commande d'un même sort : jugés ensemble. */
  const sorts = new Map<string, { cle: string; valeur: string }[]>();
  let parcouru = 0;
  const compter = (n: number, profondeur: number) => {
    parcouru += n + 1;
    if (
      parcouru > PARCOURS_MAX ||
      profondeur > PROFONDEUR_MAX ||
      trouvees.length > COMMANDES_MAX
    ) {
      throw new YamlIllisible('Fichier trop gros pour être contrôlé.');
    }
  };
  const aPlat = (v: unknown, profondeur: number): string => {
    if (typeof v !== 'object' || v === null) {
      const s = String(v);
      compter(s.length, profondeur);
      return s;
    }
    compter(0, profondeur);
    return Object.entries(v)
      .map(([k, x]) => {
        const suite = aPlat(x, profondeur + 1);
        return Array.isArray(v) ? suite : `${k}: ${suite}`;
      })
      .join('\n');
  };
  const noter = (genre: string, texte: string, repere = texte) =>
    trouvees.push({
      elements: [`${genre} ${texte}`],
      extrait: texte,
      ligne: lignes.get(repere) ?? null,
    });

  const parcourir = (v: unknown, chemin: string[], profondeur: number) => {
    if (typeof v === 'string') {
      compter(v.length, profondeur);
      if (MOTIF_COMMANDE.test(v)) noter('texte', v);
      return;
    }
    compter(0, profondeur);
    if (typeof v !== 'object' || v === null) return;
    if (Array.isArray(v)) {
      for (const x of v) parcourir(x, chemin, profondeur + 1);
      return;
    }
    for (const [cle, valeur] of Object.entries(v)) {
      compter(cle.length, profondeur);
      if (MOTIF_COMMANDE.test(cle)) {
        noter('texte', `${cle}: ${aPlat(valeur, profondeur + 1)}`, cle);
      }
      // Pour Bukkit, « commands.console » est la clé « console » de « commands ».
      const suite = [...chemin, ...cle.split('.').map(normaliser)];
      const nom = suite[suite.length - 1];
      if (!inactif(valeur)) {
        if (
          suite[suite.length - 2] === 'commands' &&
          (nom === 'console' || nom === 'oppedplayer')
        ) {
          for (const x of Array.isArray(valeur) ? valeur : [valeur]) {
            noter(nom, aPlat(x, profondeur + 1));
          }
        }
        const texte =
          CLES_SORT.has(nom) || nom === 'spellclass'
            ? aPlat(valeur, profondeur + 1)
            : '';
        if (
          texte &&
          (nom !== 'spellclass' || /externalcommandspell/i.test(texte))
        ) {
          const sort = suite.slice(0, -1).join('.');
          sorts.set(sort, [
            ...(sorts.get(sort) ?? []),
            { cle: cle.slice(cle.lastIndexOf('.') + 1), valeur: texte },
          ]);
        }
      }
      parcourir(valeur, suite, profondeur + 1);
    }
  };
  for (const doc of docs) parcourir(doc, [], 0);

  for (const reglages of sorts.values()) {
    const montre =
      reglages.find((r) => normaliser(r.cle).startsWith('commandto')) ??
      reglages[0];
    trouvees.push({
      elements: reglages.map((r) => `${normaliser(r.cle)} ${r.valeur}`),
      extrait: `${montre.cle}: ${montre.valeur}`,
      ligne:
        lignes.get(montre.valeur.split('\n')[0]) ??
        lignes.get(montre.cle) ??
        null,
    });
  }
  return trouvees;
}

/**
 * Première commande de console que le nouveau contenu ajoute ou modifie, null si
 * aucune. `ancien` : version en place, null si le fichier n'existe pas.
 */
export function commandeAjoutee(
  ancien: string | null,
  nouveau: string,
): { ligne: number | null; extrait: string } | null {
  const nouvelles = commandes(nouveau);
  if (nouvelles.length === 0) return null;
  let restantes: Commande[] = [];
  try {
    restantes = ancien === null ? [] : commandes(ancien);
  } catch {
    // Version en place illisible : rien n'y est reconnu comme déjà là.
  }
  for (const n of nouvelles) {
    const contient = (a: Commande) =>
      n.elements.every((e) => a.elements.includes(e));
    const exacte = restantes.findIndex(
      (a) => a.elements.length === n.elements.length && contient(a),
    );
    const i = exacte >= 0 ? exacte : restantes.findIndex(contient);
    if (i < 0) {
      const texte = n.extrait.replace(/\s+/g, ' ').trim();
      return {
        ligne: n.ligne,
        extrait: texte.length > 120 ? `${texte.slice(0, 119)}…` : texte,
      };
    }
    restantes.splice(i, 1);
  }
  return null;
}
