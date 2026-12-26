import type { ModulePont } from '../pont/pont.service';
import type {
  Apparition,
  DetailCreatures,
  Espece,
  GroupeRegles,
  Plafonds,
  Zone,
} from './creatures.lecture';

/**
 * Règles des créatures côté API : bornes (docs/technique/CREATURES.md §3.3 et
 * §4.6), résumé d'un ordre et avant / après écrits au journal. Le plugin
 * contrôle tout une seconde fois, avec les mêmes bornes.
 */

export const MODULE_CREATURES: ModulePont = {
  nom: 'creatures',
  titre: 'Créatures',
  actions: ['apparaitre', 'retirer', 'pause', 'plafonds', 'mondes', 'regles'],
};

/** Bornes incluses. */
export const BORNES = {
  nombre: [1, 8],
  dureeMin: [5, 120],
  distance: [6, 32],
  hauteur: [-2_032, 2_031],
  coordonnee: [-30_000_000, 30_000_000],
  parJoueur: [0, 15],
  parServeur: [0, 120],
  quantite: [0.05, 10],
  groupe: [1, 8],
  repeuplementMin: [1, 1_440],
} as const satisfies Record<string, readonly [number, number]>;

export const DISTANCE_PAR_DEFAUT = 12;
export const MONDES_MAX = 20;
export const ZONES_MAX = 50;
export const APPARITIONS_MAX = 8;
export const NOM_ZONE_MAX = 40;
export const NOM_MONDE_MAX = 128;
export const MOTIF_ESPECE = /^[a-z][a-z0-9_]{0,31}$/;

/** Groupes de biomes : liste figée, dans l'ordre du §3.3. */
export const GROUPES = [
  'nether',
  'end',
  'grottes',
  'oceans',
  'rivieres',
  'savanes',
  'jungles',
  'deserts',
  'marais',
  'montagnes',
  'taigas',
  'neige',
  'forets',
  'plaines',
  'autres',
] as const;

export const ORIGINES = ['toutes', 'auto', 'staff'] as const;
export type Origine = (typeof ORIGINES)[number];

export type Lieu =
  | { type: 'joueur'; uuid: string; distance: number }
  | {
      type: 'endroit';
      monde: string;
      x: number;
      y: number | null;
      z: number;
    };

/** Une ligne de l'avant / après, telle que le journal la garde. */
export interface Changement {
  champ: string;
  avant: string;
  apres: string;
}
export const CHANGEMENTS_MAX = 60;

// ──────────────────────────── Résumés ────────────────────────────

const minuscule = (s: string) => s.charAt(0).toLowerCase() + s.slice(1);

export function resumeApparaitre(
  espece: Espece,
  nombre: number,
  lieu: Lieu,
  pseudo: string | null,
): string {
  const quoi = minuscule(nombre > 1 ? espece.pluriel : espece.nom);
  const ou =
    lieu.type === 'joueur'
      ? `près ${pseudo ? `de ${pseudo}` : 'd’un joueur'}`
      : `dans ${lieu.monde}, en ${lieu.x} ${lieu.y ?? '(sol)'} ${lieu.z}`;
  return `Faire apparaître ${nombre} ${quoi} ${ou}`;
}

export function resumeRetirer(espece: Espece | null, origine: Origine): string {
  const quoi = espece
    ? `les ${minuscule(espece.pluriel)}`
    : 'toutes les créatures';
  const pose = !espece || espece.feminin ? 'posées' : 'posés';
  const precision = {
    toutes: '',
    auto: ' des apparitions automatiques',
    staff: ` ${pose} par le staff`,
  };
  return `Retirer ${quoi}${precision[origine]}`;
}

export const resumePause = (pause: boolean) =>
  pause ? 'Mettre les apparitions en pause' : 'Relancer les apparitions';

export const resumePlafonds = (p: Plafonds) =>
  `Régler les plafonds : ${p.joueur} par joueur, ${p.serveur} sur le serveur`;

export const resumeMondes = (mondes: string[], zones: Zone[]) =>
  `Régler les mondes : ${compte(mondes.length, 'monde autorisé', 'mondes autorisés')}, ${compte(zones.length, 'zone interdite', 'zones interdites')}`;

export const resumeRegles = (changements: number) =>
  `Régler les apparitions : ${compte(changements, 'changement', 'changements')}`;

const compte = (n: number, un: string, plusieurs: string) =>
  `${n} ${n > 1 ? plusieurs : un}`;

// ──────────────────────────── Avant / après ────────────────────────────

export function changementsPlafonds(
  avant: Plafonds,
  apres: Plafonds,
): Changement[] {
  return differences([
    ['Créatures autour d’un joueur', avant.joueur, apres.joueur],
    ['Créatures sur le serveur', avant.serveur, apres.serveur],
  ]);
}

export function changementsMondes(
  avant: { mondes: string[]; zonesInterdites: Zone[] },
  apres: { mondes: string[]; zonesInterdites: Zone[] },
): Changement[] {
  const autorise = (liste: string[], monde: string) =>
    liste.includes(monde) ? 'autorisé' : 'non autorisé';
  const mondes = [...new Set([...avant.mondes, ...apres.mondes])];
  const zones = (liste: Zone[], nom: string) =>
    liste
      .filter((z) => z.nom === nom)
      .map((z) => `${z.monde}, de ${z.x1} ${z.z1} à ${z.x2} ${z.z2}`)
      .join(' ; ') || 'aucune';
  const nomsZones = [
    ...new Set(
      [...avant.zonesInterdites, ...apres.zonesInterdites].map((z) => z.nom),
    ),
  ];
  return differences([
    ...mondes.map(
      (m): Ligne => [
        `Monde ${m}`,
        autorise(avant.mondes, m),
        autorise(apres.mondes, m),
      ],
    ),
    ...nomsZones.map(
      (n): Ligne => [
        `Zone interdite « ${n} »`,
        zones(avant.zonesInterdites, n),
        zones(apres.zonesInterdites, n),
      ],
    ),
  ]);
}

export function changementsRegles(
  avant: GroupeRegles[],
  apres: GroupeRegles[],
  catalogue: DetailCreatures['catalogue'],
): Changement[] {
  const nomGroupe = (id: string) =>
    catalogue.groupes.find((g) => g.id === id)?.nom ?? id;
  const nomEspece = (id: string) =>
    catalogue.especes.find((e) => e.id === id)?.nom ?? id;
  const apparitions = (groupes: GroupeRegles[], id: string) =>
    groupes.find((g) => g.id === id)?.apparitions ?? [];

  const lignes: Ligne[] = [];
  for (const groupe of new Set([...avant, ...apres].map((g) => g.id))) {
    const a = apparitions(avant, groupe);
    const b = apparitions(apres, groupe);
    for (const espece of new Set([...a, ...b].map((x) => x.espece))) {
      const champ = `${nomGroupe(groupe)}, ${nomEspece(espece)}`;
      const x = a.find((e) => e.espece === espece);
      const y = b.find((e) => e.espece === espece);
      if (!x || !y) {
        lignes.push([champ, enUneLigne(x), enUneLigne(y)]);
        continue;
      }
      lignes.push(
        [`${champ} : quantité`, x.quantite, y.quantite],
        [`${champ} : habitat`, x.habitat, y.habitat],
        [`${champ} : taille d’un groupe`, taille(x), taille(y)],
        [
          `${champ} : repeuplement`,
          `${x.repeuplementMin} min`,
          `${y.repeuplementMin} min`,
        ],
      );
    }
  }
  return differences(lignes);
}

const taille = (a: Apparition) => `${a.groupeMin} à ${a.groupeMax}`;

const enUneLigne = (a: Apparition | undefined) =>
  a
    ? `quantité ${francais(a.quantite)}, ${a.habitat}, groupes de ${taille(a)}, repeuplement ${a.repeuplementMin} min`
    : 'absent';

type Ligne = [champ: string, avant: string | number, apres: string | number];

/** « 0,2 » : comme la page l'écrit. */
export const francais = (v: string | number) =>
  typeof v === 'number' ? String(v).replace('.', ',') : v;

/** Les lignes qui changent. */
function differences(lignes: Ligne[]): Changement[] {
  return lignes
    .filter(([, avant, apres]) => avant !== apres)
    .map(([champ, avant, apres]) => ({
      champ,
      avant: francais(avant),
      apres: francais(apres),
    }));
}

/** Au plus 60 lignes au journal ; la dernière dit alors combien il en manque. */
export function bornerChangements(tous: Changement[]): Changement[] {
  if (tous.length <= CHANGEMENTS_MAX) return tous;
  const gardes = tous.slice(0, CHANGEMENTS_MAX - 1);
  return [
    ...gardes,
    {
      champ: 'Autres changements',
      avant: '',
      apres: `${tous.length - gardes.length} de plus`,
    },
  ];
}
