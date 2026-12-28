import { load } from 'js-yaml';

/**
 * Secrets d'un fichier de réglages qu'un administrateur modifie tous les jours
 * (plugins/ShinobiCore/config.yml, PANEL_V3 §5) : masqués à la lecture, remis à
 * l'écriture. Le reste du fichier s'édite comme avant. Fonctions pures.
 */

/** Ce que l'administrateur voit à la place d'un secret. */
export const MASQUE = '"(masqué)"';

/** Clé qui porte un secret : « game-secret », pas « air-token-cost ». */
const CLE_SECRETE = /(?:^|[-_.])(?:secret|password|passwd|token|api-key)$/i;
/** « clé: valeur # note », y compris une ligne mise en commentaire. */
const LIGNE =
  /^(\s*)(#\s*)?([\w.-]+)(\s*:)(?:(\s+)("(?:[^"\\]|\\.)*"|'(?:[^']|'')*'|[^\s#].*?))?(\s*|\s+#.*)$/;

export class SecretTouche extends Error {}

interface LigneSecrete {
  index: number;
  /** Sections puis clé : « reborn.game-secret » ; « # » devant une ligne commentée. */
  chemin: string;
  avant: string;
  valeur: string;
  apres: string;
}

function lignesSecretes(lignes: string[]): LigneSecrete[] {
  const sections: { retrait: number; cle: string }[] = [];
  const vus = new Map<string, number>();
  const trouvees: LigneSecrete[] = [];
  lignes.forEach((brute, index) => {
    const m = LIGNE.exec(brute.replace(/\r$/, ''));
    if (!m) return;
    const [, retrait, diese = '', cle, deux, espace = '', valeur, apres] = m;
    if (!diese) {
      while (sections.length && sections.at(-1)!.retrait >= retrait.length) {
        sections.pop();
      }
    }
    const parents = sections.map((s) => s.cle);
    if (!diese) sections.push({ retrait: retrait.length, cle });
    if (!CLE_SECRETE.test(cle) || !valeur || /^(""|'')$/.test(valeur)) return;
    const nom = [...parents, diese ? `# ${cle}` : cle].join('.');
    const rang = (vus.get(nom) ?? 0) + 1;
    vus.set(nom, rang);
    trouvees.push({
      index,
      chemin: rang > 1 ? `${nom} (${rang})` : nom,
      avant: `${retrait}${diese}${cle}${deux}${espace}`,
      valeur,
      apres: apres + (brute.endsWith('\r') ? '\r' : ''),
    });
  });
  return trouvees;
}

/** Passe sur chaque valeur simple d'un YAML lu, avec sa clé (vide dans une liste). */
function parcourir(doc: unknown, voir: (cle: string, valeur: string) => void) {
  let restant = 100_000;
  const suivre = (v: unknown, cle: string) => {
    if (restant-- <= 0)
      throw new SecretTouche('Fichier trop gros à contrôler.');
    if (typeof v === 'object' && v !== null) {
      for (const [k, x] of Object.entries(v)) {
        voir('', k);
        suivre(x, Array.isArray(v) ? '' : k);
      }
    } else if (v !== null && v !== undefined) {
      voir(cle, typeof v === 'string' ? v : JSON.stringify(v));
    }
  };
  suivre(doc, '');
}

/**
 * Le texte, secrets masqués. Lève {@link SecretTouche} si l'un d'eux est écrit
 * d'une façon qui ne se masque pas (sur plusieurs lignes, entre accolades).
 */
export function masquerSecrets(texte: string): string {
  const lignes = texte.split('\n');
  for (const s of lignesSecretes(lignes)) {
    lignes[s.index] = `${s.avant}${MASQUE}${s.apres}`;
  }
  const masque = lignes.join('\n');
  let original: unknown;
  try {
    original = load(texte, { json: true });
  } catch {
    return masque; // Fichier abîmé : l'administrateur doit pouvoir le réparer.
  }
  const reste = new SecretTouche(
    'Un secret de ce fichier ne peut pas être masqué : seul le propriétaire l’ouvre.',
  );
  parcourir(original, (cle, valeur) => {
    if (
      CLE_SECRETE.test(cle) &&
      valeur.length >= 8 &&
      masque.includes(valeur)
    ) {
      throw reste;
    }
  });
  let relu: unknown;
  try {
    relu = load(masque, { json: true });
  } catch {
    throw reste;
  }
  parcourir(relu, (cle, valeur) => {
    if (CLE_SECRETE.test(cle) && valeur && valeur !== MASQUE.slice(1, -1)) {
      throw reste;
    }
  });
  return masque;
}

/**
 * Le texte à écrire, secrets de la version en place remis à leur ligne. Lève
 * {@link SecretTouche} si l'un d'eux a été changé, retiré ou déplacé : il
 * sortirait sinon du fichier par un autre réglage (un message du jeu, par
 * exemple).
 */
export function remettreSecrets(enPlace: string, nouveau: string): string {
  const anciens = new Map(
    lignesSecretes(enPlace.split('\n')).map((s) => [s.chemin, s.valeur]),
  );
  if (anciens.size === 0) {
    // Fichier vidé par une écriture coupée, ou retiré : rien à remettre.
    if (nouveau.includes(MASQUE.slice(1, -1))) {
      throw new SecretTouche(
        'Les secrets de ce fichier ne sont plus sur le serveur : seul le propriétaire le remet en état.',
      );
    }
    return nouveau;
  }

  const lignes = nouveau.split('\n');
  const presents = new Set<string>();
  for (const s of lignesSecretes(lignes)) {
    const ancien = anciens.get(s.chemin);
    if (ancien === undefined) continue;
    if (s.valeur !== MASQUE && s.valeur !== ancien) continue;
    lignes[s.index] = `${s.avant}${ancien}${s.apres}`;
    presents.add(s.chemin);
  }
  const manquant = [...anciens.keys()].find((c) => !presents.has(c));
  if (manquant) {
    throw new SecretTouche(
      `« ${manquant} » porte un secret : seul le propriétaire le change ou le retire. Remets la ligne comme elle était.`,
    );
  }
  const texte = lignes.join('\n');
  verifierPlace(texte, anciens);
  return texte;
}

/** Chaque secret n'est lu, dans le YAML final, que sous une clé de secret. */
function verifierPlace(texte: string, anciens: ReadonlyMap<string, string>) {
  const deplace = new SecretTouche(
    'Une valeur masquée a été déplacée : remets-la sur sa ligne.',
  );
  if (texte.includes(MASQUE.slice(1, -1))) throw deplace;
  let doc: unknown;
  try {
    doc = load(texte, { json: true });
  } catch (e) {
    const ligne = (e as { mark?: { line?: number } }).mark?.line;
    throw new SecretTouche(
      `Ce fichier n’est pas un YAML lisible${
        ligne === undefined ? '' : ` (ligne ${ligne + 1})`
      } : corrige-le avant de l’enregistrer.`,
    );
  }
  const secrets = [...anciens.values()].map((v) =>
    v.replace(/^["']|["']$/g, ''),
  );
  parcourir(doc, (cle, valeur) => {
    if (!CLE_SECRETE.test(cle) && secrets.some((s) => valeur.includes(s))) {
      throw deplace;
    }
  });
}
