import { nombre } from '@/lib/format';
import { nomEspece, type ActionOrdre, type Apparition, type Espece, type Regles, type ZoneInterdite } from './types';

/**
 * Réglages des apparitions, sans affichage : ce que l'on saisit, ce qui a
 * changé, les ordres à envoyer, et la reprise d'une saisie par-dessus les
 * réglages de quelqu'un d'autre (CREATURES §4.6 et §5.6).
 */

/** Bornes du §3.3 : le plugin et l'API les contrôlent aussi. */
export const BORNES = {
  joueur: [0, 15],
  serveur: [0, 120],
  quantite: [0.05, 10],
  groupe: [1, 8],
  repeuplement: [1, 1_440],
  coordonnee: 30_000_000,
  parGroupe: 8,
  mondes: 20,
  zones: 50,
} as const;

/** Au-delà, les petits PC souffrent. */
export const JOUEUR_CONSEILLE = 8;

export const NIVEAUX = [
  { cle: 'rare', label: 'Rare', quantite: 0.2 },
  { cle: 'normal', label: 'Normal', quantite: 1 },
  { cle: 'commun', label: 'Commun', quantite: 3 },
] as const;

export const niveauDe = (quantite: number) => NIVEAUX.find((n) => n.quantite === quantite) ?? null;

/** Entier écrit dans un champ, null si ce n'en est pas un ou s'il sort du monde. */
export function entier(texte: string): number | null {
  const v = Number(texte.trim());
  return texte.trim() !== '' && Number.isInteger(v) && Math.abs(v) <= BORNES.coordonnee ? v : null;
}

/** « Rare », ou la valeur exacte quand elle n'est pas un des trois niveaux. */
export const direQuantite = (q: number) => niveauDe(q)?.label ?? `${nombre(q)} par zone`;

/** « Des groupes de 2 à 4, dans 1 zone sur 5. » */
export function phraseApparition(a: Apparition): string {
  const taille =
    a.groupeMax === 1
      ? 'Seul'
      : a.groupeMin === a.groupeMax
        ? `Par groupe de ${a.groupeMin}`
        : `Par groupe de ${a.groupeMin} à ${a.groupeMax}`;
  const ou =
    a.quantite >= 1
      ? `${nombre(a.quantite)} fois par zone de 64 × 64 blocs`
      : `dans ${nombre(Math.round(a.quantite * 100))} % des zones de 64 × 64 blocs`;
  return `${taille}, ${ou}.`;
}

/** Une créature que l'on ajoute à un groupe commence rare. */
export const nouvelleApparition = (espece: string): Apparition => ({
  espece,
  quantite: 0.2,
  habitat: 'surface',
  groupeMin: 1,
  groupeMax: 2,
  repeuplementMin: 20,
});

/** Tout ce que l'onglet « Apparitions » permet de changer. */
export interface Saisie {
  plafonds: Regles['plafonds'];
  mondes: string[];
  zonesInterdites: ZoneInterdite[];
  groupes: Record<string, Apparition[]>;
}

export const saisieDe = (r: Regles): Saisie => ({
  plafonds: r.plafonds,
  mondes: r.mondes,
  zonesInterdites: r.zonesInterdites,
  groupes: Object.fromEntries(r.groupes.map((g) => [g.id, g.apparitions])),
});

const APPARITION = ['espece', 'quantite', 'habitat', 'groupeMin', 'groupeMax', 'repeuplementMin'] as const;
const ZONE = ['nom', 'monde', 'x1', 'z1', 'x2', 'z2'] as const;
/** Même contenu, quel que soit l'ordre des champs dans le JSON reçu. */
const cleApparition = (a: Apparition) => JSON.stringify(APPARITION.map((c) => a[c]));
export const cleZone = (z: ZoneInterdite) => JSON.stringify(ZONE.map((c) => z[c]));
const clesTriees = <T>(l: readonly T[], cle: (x: T) => string) => l.map(cle).sort().join('\n');
const memes = <T>(a: readonly T[] = [], b: readonly T[] = [], cle: (x: T) => string) =>
  clesTriees(a, cle) === clesTriees(b, cle);
const lui = (s: string) => s;

const groupesDe = (...s: Saisie[]) => [...new Set(s.flatMap((x) => Object.keys(x.groupes)))];

/** Groupe de biomes différent d'une saisie à l'autre. */
export const groupeChange = (a: Saisie, b: Saisie, id: string) =>
  !memes(a.groupes[id], b.groupes[id], cleApparition);

/** Ce qui a changé, en quelques mots (« Forêts », « plafond du serveur »). */
export function changements(avant: Saisie, apres: Saisie, nomGroupe: (id: string) => string): string[] {
  const l = groupesDe(avant, apres)
    .filter((id) => groupeChange(avant, apres, id))
    .map(nomGroupe);
  if (avant.plafonds.joueur !== apres.plafonds.joueur) l.push('plafond autour d’un joueur');
  if (avant.plafonds.serveur !== apres.plafonds.serveur) l.push('plafond du serveur');
  if (!memes(avant.mondes, apres.mondes, lui)) l.push('mondes');
  if (!memes(avant.zonesInterdites, apres.zonesInterdites, cleZone)) l.push('zones interdites');
  return l;
}

/**
 * Un ordre par partie changée, sans son `versionBase` : chacun augmente la
 * version des réglages de 1, donc ils partent l'un après l'autre.
 */
export function ordresDe(avant: Saisie, apres: Saisie): Array<{ action: ActionOrdre; donnees: object }> {
  const l: Array<{ action: ActionOrdre; donnees: object }> = [];
  const { joueur, serveur } = apres.plafonds;
  if (avant.plafonds.joueur !== joueur || avant.plafonds.serveur !== serveur) {
    l.push({ action: 'plafonds', donnees: { joueur, serveur } });
  }
  if (!memes(avant.mondes, apres.mondes, lui) || !memes(avant.zonesInterdites, apres.zonesInterdites, cleZone)) {
    l.push({ action: 'mondes', donnees: { mondes: apres.mondes, zonesInterdites: apres.zonesInterdites } });
  }
  if (groupesDe(avant, apres).some((id) => groupeChange(avant, apres, id))) {
    const groupes = Object.entries(apres.groupes)
      .filter(([, apparitions]) => apparitions.length > 0)
      .map(([id, apparitions]) => ({ id, apparitions }));
    l.push({ action: 'regles', donnees: { groupes } });
  }
  return l;
}

/** Liste neuve, moins ce que j'ai retiré, plus ce que j'ai ajouté. */
function reprendre<T>(avant: readonly T[], miens: readonly T[], neufs: readonly T[], cle: (x: T) => string): T[] {
  const [a, m, n] = [avant, miens, neufs].map((l) => new Set(l.map(cle)));
  return [
    ...neufs.filter((x) => m!.has(cle(x)) || !a!.has(cle(x))),
    ...miens.filter((x) => !a!.has(cle(x)) && !n!.has(cle(x))),
  ];
}

/**
 * Ma saisie, partie des réglages `avant`, posée sur les réglages `neufs` d'un
 * autre : ce que j'ai touché gagne, le reste suit les siens. Une créature d'un
 * groupe compte à part des autres.
 */
export function fusionner(avant: Saisie, mienne: Saisie, neufs: Saisie): Saisie {
  const choisir = (c: 'joueur' | 'serveur') =>
    mienne.plafonds[c] !== avant.plafonds[c] ? mienne.plafonds[c] : neufs.plafonds[c];
  const groupes: Saisie['groupes'] = {};
  for (const id of groupesDe(neufs, mienne)) {
    const [a, m, n] = [avant, mienne, neufs].map((s) => new Map((s.groupes[id] ?? []).map((x) => [x.espece, x])));
    const especes = new Set([...n!.keys(), ...m!.keys()]);
    groupes[id] = [...especes].flatMap((e) => {
      const [de, a_moi, neuve] = [a!.get(e), m!.get(e), n!.get(e)];
      const touchee = (de && cleApparition(de)) !== (a_moi && cleApparition(a_moi));
      const gagne = touchee ? a_moi : neuve;
      return gagne ? [gagne] : [];
    });
  }
  return {
    plafonds: { joueur: choisir('joueur'), serveur: choisir('serveur') },
    mondes: reprendre(avant.mondes, mienne.mondes, neufs.mondes, lui),
    zonesInterdites: reprendre(avant.zonesInterdites, mienne.zonesInterdites, neufs.zonesInterdites, cleZone),
    groupes,
  };
}

/** « Sanglier normal, Loup blanc rare ». */
export const resumerGroupe = (l: readonly Apparition[], especes: readonly Espece[]) =>
  l.map((a) => ({ cle: a.espece, nom: nomEspece(a.espece, especes), quantite: direQuantite(a.quantite) }));
