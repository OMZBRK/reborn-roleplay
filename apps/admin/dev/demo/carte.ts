/**
 * Carte, météo et lumières simulées du mode démo. Le monde est inventé par le
 * code : aucune vraie carte n'est dans le dépôt. Chaque état par l'adresse :
 *
 *   /carte?carte=vide        rien de dessiné, rien de posé
 *   /carte?carte=dessin      un dessin en cours
 *   /carte?carte=charge      600 tuiles, 40 joueurs, 128 zones, 200 lumières
 *   /carte?carte=absent      RebornConsole sans la carte
 *   /carte?carte=ancienne    RebornConsole trop ancien
 *   /carte?carte=hors-ligne  serveur tombé il y a quatre minutes
 *   /carte?carte=a_activer   double authentification à activer (ou a_refaire)
 *   /carte?carte=refus       le serveur refuse chaque ordre
 *
 * Mêmes formes que l'API (apps/api/src/carte). Refus et phrases sont un
 * aperçu : l'API et le jeu font foi.
 */

import {
  METEOS,
  type JoueurCarte,
  type Lumiere,
  type Temps,
  type Tuile,
  type TypeMeteo,
  type VueCarte,
  type VueLumieres,
  type VueMeteo,
  type Zone,
} from '@/components/carte/types';
import type { RaisonDoubleAuth } from '@/components/console/types';
import type { ListeServeurs, OrdreEnvoye, Presence } from '@/components/pont/types';
import { PRESENTS, refus } from './creatures';
import { JOURNAL, uuidDe } from './scene';

type Module = 'carte' | 'meteo' | 'lumieres';
const S = 1_000;
const MIN = 60 * S;
const OUVERTURE = Date.now();
const scenario = () => new URLSearchParams(window.location.search).get('carte');
const CHARGE = scenario() === 'charge';
const VIDE = scenario() === 'vide';

// ── Un monde inventé ──────────────────────────────

const COTE = 256;
/** Hasard toujours pareil pour un même point. */
const hasard = (x: number, z: number) => {
  let h = Math.imul(x, 374761393) + Math.imul(z, 668265263);
  h = Math.imul(h ^ (h >>> 13), 1274126177);
  h = Math.imul(h ^ (h >>> 15), 2246822519);
  return ((h ^ (h >>> 16)) >>> 0) / 4294967296;
};
function bruit(x: number, z: number) {
  const [i, j] = [Math.floor(x), Math.floor(z)];
  const [u, v] = [x - i, z - j].map((t) => t * t * (3 - 2 * t)) as [number, number];
  const a = hasard(i, j) * (1 - u) + hasard(i + 1, j) * u;
  const b = hasard(i, j + 1) * (1 - u) + hasard(i + 1, j + 1) * u;
  return a * (1 - v) + b * v;
}
const EAU = 0.4;
const VILLAGE = { x: 60, z: 20, r: 150 };
function relief(x: number, z: number) {
  const h = bruit(x / 310, z / 310) * 0.6 + bruit(x / 90 + 40, z / 90) * 0.28 + bruit(x / 22, z / 22 + 90) * 0.12;
  // Le village est sur une plaine.
  const pres = Math.min(1, Math.max(0, 2 - Math.hypot(x - VILLAGE.x, z - VILLAGE.z) / VILLAGE.r));
  return h * (1 - pres) + (0.48 + h * 0.08) * pres;
}

const CHEMIN = [168, 146, 104];
const TOITS = [[142, 58, 44], [92, 64, 44], [70, 92, 120]];

/** Couleur d'un bloc vu du ciel. */
function sol(x: number, z: number, h: number): readonly number[] {
  if (h < EAU) return h < EAU - 0.07 ? [52, 78, 160] : [66, 98, 186];
  const d = Math.hypot(x - VILLAGE.x, z - VILLAGE.z);
  if (d < VILLAGE.r) {
    const [cx, cz] = [Math.floor(x / 26), Math.floor(z / 26)];
    const [rx, rz] = [x - cx * 26, z - cz * 26];
    if (rx < 4 || rz < 4) return CHEMIN;
    const maison = rx > 7 && rx < 20 && rz > 7 && rz < 7 + 6 + hasard(cx, cz) * 8;
    if (maison && hasard(cx + 9, cz) > 0.25) return TOITS[Math.floor(hasard(cx, cz + 9) * 3)]!;
  } else if (Math.abs(z - 20 - Math.sin(x / 70) * 22) < 2.5) return CHEMIN;
  if (h < EAU + 0.025) return [219, 207, 154];
  if (h > 0.71) return [232, 238, 240];
  if (h > 0.64) return [124, 124, 124];
  const chaleur = bruit(x / 420 + 7, z / 420 - 3);
  if (chaleur > 0.7) return [214, 196, 138];
  if (d > VILLAGE.r && bruit(x / 60 - 11, z / 60) > 0.52 && hasard(x >> 2, z >> 2) > 0.3) return [46, 92, 34];
  return [104, 150, 58];
}

/** Dessiné autour du village, en terrains de 16 × 16 : le bord n'est pas droit. */
const dessine = (x: number, z: number) =>
  CHARGE || Math.hypot((x >> 4) - 6, (z >> 4) - 2) < 52 + bruit(x / 200, z / 200) * 14;

async function image(tx: number, tz: number): Promise<string> {
  const c = document.createElement('canvas');
  c.width = c.height = COTE;
  const ctx = c.getContext('2d')!;
  const pixels = ctx.createImageData(COTE, COTE);
  for (let i = 0; i < COTE; i++) {
    const x = tx * COTE + i;
    let nord = relief(x, tz * COTE - 1);
    for (let j = 0; j < COTE; j++) {
      const z = tz * COTE + j;
      const h = relief(x, z);
      // Ombre du relief, comme sur une carte du jeu.
      const pente = h < EAU ? 0 : h - nord;
      nord = h;
      if (!dessine(x, z)) continue;
      const ombre = (pente > 0.0012 ? 1.08 : pente < -0.0012 ? 0.84 : 0.95) + hasard(x, z) * 0.05;
      const o = (j * COTE + i) * 4;
      sol(x, z, h).forEach((v, k) => (pixels.data[o + k] = v * ombre));
      pixels.data[o + 3] = 255;
    }
  }
  ctx.putImageData(pixels, 0, 0);
  const png = await new Promise<Blob | null>((fini) => c.toBlob(fini));
  return URL.createObjectURL(png!);
}

/** 600 tuiles en charge, sinon une quarantaine ; dessinées à la première demande. */
let tuiles: Promise<Tuile[]> | null = null;
let versionCarte = 1;
async function dessinerTuiles(): Promise<Tuile[]> {
  const l: Tuile[] = [];
  const [x1, x2, z1, z2] = CHARGE ? [-15, 14, -10, 9] : [-4, 4, -5, 4];
  for (let x = x1; x <= x2; x++) {
    for (let z = z1; z <= z2; z++) {
      const coins = [0, 128, 255].flatMap((i) => [0, 128, 255].map((j) => dessine(x * COTE + i, z * COTE + j)));
      if (coins.some(Boolean)) l.push({ x, z, v: await image(x, z) });
    }
  }
  return l;
}

// ── État du serveur ──────────────────────────────

const limites = { rayonMin: 64, rayonMax: 1024 };
const joueurs: JoueurCarte[] = VIDE
  ? []
  : [
      ...PRESENTS.map(([pseudo], i) => ({
        pseudo,
        x: [34, 88, -140, 212, 45][i]!,
        z: [12, 58, -96, 140, 70][i]!,
      })),
      { pseudo: 'Mokuren', x: 62, z: 24 },
      ...Array.from({ length: CHARGE ? 34 : 0 }, (_, i) => ({
        pseudo: `Joueur_${i + 1}`,
        x: Math.round((hasard(i, 1) - 0.5) * 6_000),
        z: Math.round((hasard(i, 2) - 0.5) * 4_000),
      })),
    ].map((j) => ({ ...j, uuid: uuidDe(j.pseudo), monde: 'world', y: 68 }));

const TYPES: readonly TypeMeteo[] = ['pluie', 'sable', 'brume', 'blizzard', 'tempetesable'];
const zone = (id: number, nom: string | null, x: number, z: number, rayon: number, type: TypeMeteo, intensite: number, reste: number | null, source: Zone['source'] = 'panel'): Zone => ({
  id, nom, monde: 'world', x, z, rayon, type, intensite, source,
  finA: reste === null ? null : OUVERTURE + reste * MIN,
  auteur: source === 'jeu' ? 'Lysandre' : 'Asuka',
});
let zones: Zone[] = VIDE
  ? []
  : CHARGE
    ? Array.from({ length: 128 }, (_, i) =>
        zone(i + 1, `Zone ${i + 1}`, Math.round((hasard(i, 3) - 0.5) * 7_000), Math.round((hasard(i, 4) - 0.5) * 4_600), 60 + Math.round(hasard(i, 5) * 240), TYPES[i % 5]!, 60, null, i % 2 ? 'jeu' : 'panel'),
      )
    : [
        zone(3, 'Lac brumeux', -230, 180, 130, 'brume', 45, null),
        zone(4, 'Col du nord', 180, -330, 160, 'blizzard', 75, 96),
        zone(7, null, 420, 120, 90, 'sable', 60, 24, 'jeu'),
      ];
const lumiere = (id: number, nom: string | null, x: number, z: number, niveau: number, allumee = true): Lumiere => ({
  id, nom, monde: 'world', x, y: 71, z, niveau, allumee, auteur: id % 3 ? 'Renji' : 'Asuka', poseeA: OUVERTURE - (40 - id) * 47 * MIN,
});
let lumieres: Lumiere[] = VIDE
  ? []
  : CHARGE
    ? Array.from({ length: 200 }, (_, i) =>
        lumiere(i + 1, `Lumière ${i + 1}`, Math.round((hasard(i, 6) - 0.5) * 3_000), Math.round((hasard(i, 7) - 0.5) * 2_000), 6 + (i % 10), i % 5 > 0),
      )
    : [
        lumiere(1, 'Porte nord', 58, -122, 14),
        lumiere(2, 'Porte sud', 60, 164, 14),
        lumiere(4, 'Place du marché', 84, 32, 12),
        lumiere(5, 'Ruelle des forgerons', 8, 58, 9),
        lumiere(8, null, 122, -20, 10, false),
        lumiere(9, 'Pont de l’est', 216, 22, 12),
        lumiere(11, 'Terrain d’entraînement', -44, -18, 15, false),
      ];
let globale: Temps = { type: 'clair', intensite: 100, finA: null };
let meteoMonde: Temps | null = VIDE || CHARGE ? null : { type: 'pluie', intensite: 40, finA: OUVERTURE + 18 * MIN };
let dessin: { depuis: number; total: number } | null = scenario() === 'dessin' ? { depuis: OUVERTURE - 6 * S, total: 1_089 } : null;
const PAR_SECONDE = 28;
const version: Record<Module, number> = { carte: 1, meteo: 1, lumieres: 1 };
const ordres: Record<Module, OrdreEnvoye[]> = { carte: [], meteo: [], lumieres: [] };

// ── Ordres ──────────────────────────────

const s_ = (n: number) => (n > 1 ? 's' : '');
const pendant = (min: number | null | undefined) => (min ? `pendant ${min} min` : 'sans fin');
const finDans = (min: number | null | undefined) => (min ? Date.now() + min * MIN : null);
const nomme = (l: { id: number; nom: string | null }) => `n°${l.id}${l.nom ? ` « ${l.nom} »` : ''}`;
const libre = (l: ReadonlyArray<{ id: number }>) => Math.max(0, ...l.map((x) => x.id)) + 1;
const meteo = (t: TypeMeteo) => METEOS[t].nom.toLowerCase();

type Corps = Record<string, unknown>;
/** Résumé de l'ordre, et son effet : la phrase du jeu, ou `null` pour ce qui n'existe plus. */
function preparer(module: Module, action: string, c: Corps, acteur: string): [string, () => string | null] | null {
  const temps = () => ({ type: c.type as TypeMeteo, intensite: c.intensite as number, finA: finDans(c.dureeMin as number | null) });
  const { id, ids = [], nom = null } = c as { id: number; ids?: number[]; nom?: string | null };
  switch (`${module}.${action}`) {
    case 'carte.dessiner': {
      const { x, z, rayon } = c as { x: number; z: number; rayon: number };
      return [
        `Dessiner la carte, ${rayon} blocs autour de x ${x}, z ${z}`,
        () => {
          dessin = { depuis: Date.now(), total: (Math.floor(rayon / 8) + 1) ** 2 };
          return `Dessin lancé : ${rayon} blocs autour de ${x}, ${z}.`;
        },
      ];
    }
    case 'carte.arreter':
      return [
        'Arrêter le dessin de la carte',
        () => {
          const fait = avancement();
          dessin = null;
          return fait ? `Dessin arrêté à ${Math.floor((100 * fait.fait) / fait.total)} %.` : null;
        },
      ];
    case 'meteo.poser':
      return [
        `Poser une zone de ${meteo(c.type as TypeMeteo)}`,
        () => {
          const z = { ...c, ...temps(), id: libre(zones), nom, source: 'panel', auteur: acteur } as unknown as Zone;
          zones = [...zones, z];
          return `Zone ${nomme(z)} posée : ${meteo(z.type)} ${z.intensite} % ${pendant(c.dureeMin as number)}, ${z.rayon} blocs autour de ${z.x}, ${z.z} (${z.monde}).`;
        },
      ];
    case 'meteo.modifier':
      return [
        `Modifier la zone n°${id}`,
        () => {
          const z = zones.find((x) => x.id === id);
          if (!z) return null;
          const { dureeMin, ...suite } = c as Partial<Zone> & { dureeMin?: number | null };
          zones = zones.map((x) => (x === z ? { ...x, ...suite, ...(dureeMin !== undefined && { finA: finDans(dureeMin) }) } : x));
          return `Zone ${nomme({ ...z, ...suite })} modifiée.`;
        },
      ];
    case 'meteo.retirer':
      return [
        `Retirer la zone n°${id}`,
        () => {
          const z = zones.find((x) => x.id === id);
          zones = zones.filter((x) => x !== z);
          return z ? `Zone ${nomme(z)} retirée.` : null;
        },
      ];
    case 'meteo.globale':
      return [
        `Météo du serveur : ${meteo(c.type as TypeMeteo)}`,
        () => {
          globale = temps();
          meteoMonde = null;
          return `Météo du serveur : ${meteo(globale.type)}, ${pendant(c.dureeMin as number)}.`;
        },
      ];
    case 'meteo.monde':
      return [
        `Météo de ${String(c.monde)} : ${meteo(c.type as TypeMeteo)}`,
        () => {
          meteoMonde = c.type === 'clair' && !c.dureeMin ? null : temps();
          return meteoMonde
            ? `Météo de ${String(c.monde)} : ${meteo(meteoMonde.type)}, ${pendant(c.dureeMin as number)}.`
            : `${String(c.monde)} suit de nouveau la météo du serveur.`;
        },
      ];
    case 'lumieres.poser': {
      const lieu = c.lieu as { type: string; uuid?: string; monde?: string; x?: number; y?: number | null; z?: number; hauteur?: number };
      const j = joueurs.find((x) => x.uuid === lieu.uuid);
      return [
        `Poser une lumière de niveau ${String(c.niveau)}${j ? ` près de ${j.pseudo}` : ''}`,
        () => {
          const l: Lumiere = {
            id: libre(lumieres), nom, niveau: c.niveau as number, allumee: true, auteur: acteur, poseeA: Date.now(),
            monde: j?.monde ?? lieu.monde!, x: j?.x ?? lieu.x!, y: j ? j.y + 1 : (lieu.y ?? 65 + (lieu.hauteur ?? 3)), z: j?.z ?? lieu.z!,
          };
          lumieres = [...lumieres, l];
          return `Lumière ${nomme(l)} posée en ${l.x}, ${l.y}, ${l.z} (${l.monde}), niveau ${l.niveau}.`;
        },
      ];
    }
    case 'lumieres.modifier':
      return [
        `Modifier la lumière n°${id}`,
        () => {
          const l = lumieres.find((x) => x.id === id);
          lumieres = lumieres.map((x) => (x === l ? { ...x, ...(c as Partial<Lumiere>) } : x));
          return l ? `Lumière ${nomme({ ...l, ...(c as Partial<Lumiere>) })} modifiée.` : null;
        },
      ];
    case 'lumieres.allumer':
      return [
        `${c.allumee ? 'Allumer' : 'Éteindre'} ${ids.length} lumière${s_(ids.length)}`,
        () => {
          lumieres = lumieres.map((x) => (ids.includes(x.id) ? { ...x, allumee: !!c.allumee } : x));
          return `${ids.length} lumière${s_(ids.length)} ${c.allumee ? 'allumée' : 'éteinte'}${s_(ids.length)}.`;
        },
      ];
    case 'lumieres.retirer':
      return [
        `Retirer ${ids.length} lumière${s_(ids.length)}`,
        () => {
          lumieres = lumieres.filter((x) => !ids.includes(x.id));
          return `${ids.length} lumière${s_(ids.length)} retirée${s_(ids.length)}.`;
        },
      ];
    case 'lumieres.verifier':
      return [
        'Vérifier les lumières',
        () => {
          const n = lumieres.filter((l) => l.allumee).length;
          return `Aucune lumière à reposer : ${n} lumière${s_(n)} allumée${s_(n)}, tout est en place.`;
        },
      ];
    default:
      return null;
  }
}

function inscrire(module: Module, action: string, acteur: string, metadata: object) {
  JOURNAL.push({
    id: `l-${crypto.randomUUID()}`,
    action: `${module}.${action}`,
    acteur,
    cible: null,
    targetEntity: `${module}:dev`,
    metadata: metadata as (typeof JOURNAL)[number]['metadata'],
    source: action === 'issue' ? 'system' : 'panel',
    createdAt: new Date().toISOString(),
  });
}

function envoyer(module: Module, action: string, corps: Corps, acteur: string) {
  const ordre = preparer(module, action, corps, acteur);
  if (!ordre) return refus(404, 'Introuvable.');
  const [resume, agir] = ordre;
  const o: OrdreEnvoye = { id: crypto.randomUUID(), action, resume, acteur, t: Date.now(), etat: 'attente', detail: null };
  ordres[module].unshift(o);
  inscrire(module, action, acteur, { id: o.id, resume, donnees: corps });
  window.setTimeout(() => {
    const phrase = scenario() === 'refus' ? 'Les ordres du panel sont coupés sur ce serveur.' : agir();
    o.etat = scenario() === 'refus' || !phrase ? 'refusee' : 'faite';
    o.detail = phrase ?? 'Ce n’est plus là.';
    version[module]++;
    inscrire(module, 'issue', acteur, { id: o.id, action, issue: o.etat, detail: o.detail });
  }, 700);
  return { id: o.id, action, expireA: o.t + 30 * S };
}

// ── Routes ──────────────────────────────

function avancement(): VueCarte['travail'] {
  if (!dessin) return null;
  const fait = Math.floor(((Date.now() - dessin.depuis) / S) * PAR_SECONDE);
  if (fait < dessin.total) return { monde: 'world', fait, total: dessin.total };
  dessin = null;
  version.carte = ++versionCarte;
  return null;
}

function presence(id: string): Presence {
  const sc = scenario();
  const enLigne = id === 'build' || (id === 'dev' && sc !== 'hors-ligne');
  return {
    enLigne,
    derniereNouvelle: enLigne ? Date.now() - 400 : id === 'dev' ? OUVERTURE - 4 * MIN : null,
    installation:
      id === 'prod' ? 'inconnu' : id === 'build' || sc === 'absent' ? 'absent' : sc === 'ancienne' ? 'console_ancienne' : 'oui',
    versionPlugin: null,
  };
}

/** /admin/carte, /admin/meteo, /admin/lumieres, et derrière chacun un serveur et ses ordres. */
export async function carteDemo(
  module: Module,
  methode: string,
  [, , id, quoi]: string[],
  params: URLSearchParams,
  corps: Corps | undefined,
  peut: (capacite: string) => boolean,
  acteur: string,
): Promise<unknown> {
  const sc = scenario();
  const interdit = refus(403, 'Ton grade n’a pas accès à cette action.');
  if (!peut('carte.voir')) return interdit;
  const raison = sc === 'a_activer' || sc === 'a_refaire' ? (sc as RaisonDoubleAuth) : null;
  if (!id) {
    const liste: ListeServeurs = { raison, serveurs: ['dev', 'build', 'prod'].map((x) => ({ id: x, ...presence(x) })) };
    return liste;
  }
  const p = presence(id);
  if (methode === 'POST') {
    if (!peut(module === 'carte' ? 'carte.dessiner' : `${module}.poser`)) return interdit;
    if (raison) return refus(403, 'Active la double authentification pour agir.', { code: 'DOUBLE_AUTH_REQUISE', raison });
    if (!p.enLigne) return refus(409, 'Ce serveur est hors ligne : rien n’est parti.', { code: 'HORS_LIGNE' });
    return envoyer(module, quoi ?? '', corps ?? {}, acteur);
  }
  if (quoi === 'ordres') return { ordres: ordres[module].slice(0, Number(params.get('limite') ?? 20)) };

  const connu = p.installation === 'oui';
  const empreinte = connu ? `${version[module]}-${OUVERTURE.toString(36)}` : null;
  const commun = {
    ...p,
    retardMs: 400,
    etatA: connu ? (p.enLigne ? Date.now() - 600 : OUVERTURE - 4 * MIN) : null,
    empreinte,
    ordres: ordres[module].slice(0, 10).map((o) => ({ ...o })),
  };
  const neuf = connu && params.get('empreinte') !== empreinte;
  if (module === 'meteo') {
    zones = zones.filter((z) => z.finA === null || z.finA > Date.now());
    const r: VueMeteo = {
      ...commun,
      etat: connu ? { total: zones.length } : null,
      detail: neuf
        ? {
            limites: { zones: 64, rayonMin: 8, rayonMax: 2_000 },
            types: TYPES.map((t) => ({ id: t, nom: METEOS[t].nom, visibilite: t === 'blizzard' || t === 'tempetesable' })),
            zones,
            globale,
            mondes: ['world', 'world_nether', 'world_the_end'].map((nom) => ({ nom, meteo: nom === 'world' ? meteoMonde : null })),
          }
        : null,
    };
    return r;
  }
  if (module === 'lumieres') {
    const r: VueLumieres = {
      ...commun,
      etat: connu ? { total: lumieres.length, allumees: lumieres.filter((l) => l.allumee).length } : null,
      detail: neuf ? { limites: { total: 200, niveauMax: 15, hauteurMax: 32 }, lumieres } : null,
    };
    return r;
  }
  const travail = avancement();
  // Un pas toutes les quelques secondes, pour que les têtes bougent.
  const pas = Math.floor(Date.now() / (4 * S));
  tuiles ??= VIDE && versionCarte === 1 ? null : dessinerTuiles();
  const images = connu && tuiles ? await tuiles : [];
  const r: VueCarte = {
    ...commun,
    empreinte: empreinte ?? '',
    mondes: connu
      ? [
          { nom: 'world', dessinable: true, charge: true, adresse: '{v}', tuiles: neuf ? images : null },
          { nom: 'world_nether', dessinable: false, charge: true, adresse: '{v}', tuiles: neuf ? [] : null },
          { nom: 'world_the_end', dessinable: true, charge: true, adresse: '{v}', tuiles: neuf ? [] : null },
        ]
      : [],
    joueurs: connu
      ? joueurs.map((j, i) => ({ ...j, x: j.x + Math.round(hasard(i, pas) * 6), z: j.z + Math.round(hasard(pas, i) * 6) }))
      : [],
    travail,
    attente: 0,
    limites,
  };
  return r;
}
