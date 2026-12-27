/**
 * Créatures simulées du mode démo : trois serveurs, une faune qui vit, des
 * ordres qui aboutissent, et chaque état de la page par l'adresse :
 *
 *   /creatures?creatures=vide        installé, rien de réglé, rien en jeu
 *   /creatures?creatures=aucun       aucun serveur relié
 *   /creatures?creatures=absent      plugin pas installé
 *   /creatures?creatures=ancienne    RebornConsole trop ancien
 *   /creatures?creatures=hors-ligne  serveur tombé il y a quatre minutes
 *   /creatures?creatures=a_activer   double authentification à activer (ou a_refaire)
 *   /creatures?creatures=conflit     quelqu'un change les forêts dès qu'on enregistre ou au bout de 12 s
 *   /creatures?creatures=refus       le serveur refuse chaque ordre
 *   /creatures?creatures=muet        le serveur reçoit les ordres sans jamais répondre
 *   /creatures?creatures=coupure     l'API ne répond plus au bout de 8 s
 *   /creatures?creatures=fige        le jeu se fige au bout de 6 s, RebornConsole répond toujours
 *   /creatures?creatures=alerte      une créature abîmée, et le serveur le dit
 *
 * Mêmes formes que docs/technique/CREATURES.md §4 et §5. Bornes et refus sont
 * un aperçu : l'API et le plugin font foi.
 */

import type {
  ActionOrdre,
  Apparition,
  Detail,
  EtatFaune,
  Lieu,
  Regles,
  ReponseServeur,
} from '@/components/creatures/types';
import type { EtatCommande, RaisonDoubleAuth } from '@/components/console/types';
import type { Installation, ListeServeurs, OrdreEnvoye } from '@/components/pont/types';
import { JOURNAL, uuidDe } from './scene';

const S = 1_000;
const MIN = 60 * S;
const OUVERTURE = Date.now();

const scenario = () => new URLSearchParams(window.location.search).get('creatures');

// ── Serveurs ──────────────────────────────

const GROUPES = [
  ['nether', 'Nether'],
  ['end', 'End'],
  ['grottes', 'Grottes'],
  ['oceans', 'Océans'],
  ['rivieres', 'Rivières et plages'],
  ['savanes', 'Savanes'],
  ['jungles', 'Jungles'],
  ['deserts', 'Déserts et badlands'],
  ['marais', 'Marais'],
  ['montagnes', 'Montagnes'],
  ['taigas', 'Taïgas'],
  ['neige', 'Neige'],
  ['forets', 'Forêts'],
  ['plaines', 'Plaines'],
  ['autres', 'Autres'],
].map(([id, nom]) => ({ id: id!, nom: nom! }));

const sanglier = (quantite: number, groupeMin = 1, groupeMax = 3): Apparition => ({
  espece: 'sanglier',
  quantite,
  habitat: 'surface',
  groupeMin,
  groupeMax,
  repeuplementMin: 10,
});
const loup = (quantite: number): Apparition => ({
  espece: 'loup_blanc',
  quantite,
  habitat: 'surface',
  groupeMin: 2,
  groupeMax: 4,
  repeuplementMin: 20,
});

interface ServeurDemo {
  installation: Installation;
  pause: boolean;
  especes: Record<string, { auto: number; staff: number }>;
  regles: Regles;
  ordres: OrdreEnvoye[];
}

function creer(installation: Installation, vide: boolean): ServeurDemo {
  return {
    installation,
    pause: vide,
    especes: vide
      ? { sanglier: { auto: 0, staff: 0 }, loup_blanc: { auto: 0, staff: 0 } }
      : { sanglier: { auto: 21, staff: 0 }, loup_blanc: { auto: 8, staff: 3 } },
    regles: {
      version: vide ? 1 : 12,
      modifieA: vide ? 0 : OUVERTURE - 26 * 60 * MIN,
      modifiePar: vide ? '' : 'Mokuren',
      plafonds: { joueur: 6, serveur: 60 },
      mondes: vide ? [] : ['world'],
      zonesInterdites: vide
        ? []
        : [{ nom: 'Village de Konoha', monde: 'world', x1: -240, z1: -180, x2: 260, z2: 310 }],
      groupes: [
        { id: 'forets', apparitions: vide ? [sanglier(1)] : [sanglier(1), loup(0.2)] },
        { id: 'taigas', apparitions: [loup(0.2)] },
        { id: 'neige', apparitions: [loup(vide ? 0.2 : 1)] },
        ...(vide ? [] : [{ id: 'plaines', apparitions: [sanglier(0.5, 2, 4)] }]),
      ],
    },
    ordres: [],
  };
}

const SERVEURS: Record<string, ServeurDemo> = {
  dev: creer(
    scenario() === 'absent' ? 'absent' : scenario() === 'ancienne' ? 'console_ancienne' : 'oui',
    scenario() === 'vide',
  ),
  build: creer('absent', true),
  prod: creer('inconnu', true),
};

export const PRESENTS = [
  ['Lysandre', 4],
  ['Natsuki_', 0],
  ['Kenzo', 2],
  ['Tobiwan', 5],
  ['Yumeko', 0],
] as const;

function envoye(acteur: string, action: ActionOrdre, resume: string, ilYa: number, etat: EtatCommande, detail: string | null) {
  SERVEURS.dev!.ordres.unshift({ id: crypto.randomUUID(), acteur, action, resume, t: OUVERTURE - ilYa, etat, detail });
}
if (scenario() !== 'vide') {
  envoye('Mokuren', 'regles', 'Régler les apparitions : 2 changements', 26 * 60 * MIN, 'faite', 'Réglages enregistrés (version 12).');
  envoye('Asuka', 'pause', 'Mettre les apparitions en pause', 190 * MIN, 'faite', 'Apparitions en pause.');
  envoye('Asuka', 'pause', 'Relancer les apparitions', 172 * MIN, 'faite', 'Apparitions relancées.');
  envoye('Renji', 'apparaitre', 'Faire apparaître 5 sangliers près de Mizu_No', 64 * MIN, 'refusee', 'Ce joueur n’est plus en ligne.');
  envoye('Asuka', 'apparaitre', 'Faire apparaître 3 loups blancs près de Lysandre', 9 * MIN, 'faite', '3 loups blancs posés près de Lysandre.');
}

let numero = 0;
function inscrire(acteur: string, action: string, serveur: string, metadata: Record<string, unknown>, t = Date.now()) {
  JOURNAL.push({
    id: `l-creatures-${++numero}`,
    action: `creatures.${action}`,
    acteur,
    cible: null,
    targetEntity: `creatures:${serveur}`,
    metadata: metadata as (typeof JOURNAL)[number]['metadata'],
    source: action === 'issue' ? 'system' : 'panel',
    createdAt: new Date(t).toISOString(),
  });
}
inscrire(
  'Mokuren',
  'regles',
  'dev',
  {
    resume: 'Régler les apparitions : 2 changements',
    versionBase: 11,
    changements: [
      { champ: 'Neige, Loup blanc : quantité', avant: '0,2', apres: '1' },
      { champ: 'Plaines, Sanglier', avant: 'absent', apres: 'quantité 0,5, surface, groupes de 2 à 4, repeuplement 10 min' },
    ],
  },
  OUVERTURE - 26 * 60 * MIN,
);
inscrire(
  'Asuka',
  'apparaitre',
  'dev',
  {
    resume: 'Faire apparaître 3 loups blancs près de Lysandre',
    espece: 'loup_blanc',
    nombre: 3,
    dureeMin: 30,
    lieu: { type: 'joueur', pseudo: 'Lysandre', distance: 12 },
  },
  OUVERTURE - 9 * MIN,
);

const enLigne = (id: string) => id !== 'prod' && !(id === 'dev' && scenario() === 'hors-ligne');
/** Heure où le jeu s'est figé, null tant qu'il tourne. */
const figeA = (id: string) =>
  id === 'dev' && scenario() === 'fige' && Date.now() - OUVERTURE > 6 * S ? OUVERTURE + 6 * S : null;
const total = (s: ServeurDemo, o: 'auto' | 'staff') => Object.values(s.especes).reduce((n, e) => n + e[o], 0);

/** La faune va et vient, sans dépasser ses plafonds. */
let dernierSouffle = OUVERTURE;
function vivre(s: ServeurDemo) {
  if (Date.now() - dernierSouffle < 6 * S || s.pause || s.regles.mondes.length === 0) return;
  dernierSouffle = Date.now();
  const e = s.especes.sanglier!;
  const plafond = Math.min(24, s.regles.plafonds.serveur - s.especes.loup_blanc!.auto);
  e.auto = Math.max(0, e.auto + (e.auto < plafond ? 1 : -2));
}

function presence(id: string, s: ServeurDemo) {
  const ok = enLigne(id);
  return {
    enLigne: ok,
    derniereNouvelle: id === 'prod' ? null : ok ? Date.now() - 400 : OUVERTURE - 4 * MIN,
    installation: s.installation,
    versionPlugin: s.installation === 'oui' ? '1.0.0' : null,
  };
}

const probleme = () => (scenario() === 'alerte' ? 'loup_blanc.yml, vie : de 1 à 1 000.' : null);

function etatDe(s: ServeurDemo, posePermise: boolean): EtatFaune {
  return {
    pause: s.pause,
    versionRegles: s.regles.version,
    presentes: { auto: total(s, 'auto'), staff: total(s, 'staff') },
    especes: Object.entries(s.especes).map(([id, n]) => ({ id, ...n })),
    joueurs:
      scenario() === 'vide' || !posePermise
        ? []
        : PRESENTS.map(([pseudo, autour]) => ({ uuid: uuidDe(pseudo), pseudo, monde: 'world', autour })),
    alerte:
      probleme() && 'Le fichier des réglages était abîmé : la dernière copie correcte a été reprise.',
  };
}

function detailDe(s: ServeurDemo): Detail {
  return {
    regles: s.regles,
    catalogue: {
      especes: [
        { id: 'sanglier', nom: 'Sanglier', pluriel: 'Sangliers', feminin: false, caractere: 'neutre', vie: 40, degats: 8, probleme: null },
        { id: 'loup_blanc', nom: 'Loup blanc', pluriel: 'Loups blancs', feminin: false, caractere: 'agressif', vie: 45, degats: 6, probleme: probleme() },
      ],
      groupes: GROUPES,
      mondes: ['world', 'world_nether', 'world_the_end'],
    },
    limites: { parOrdre: 8, staff: 16 },
  };
}

// ── Ordres ──────────────────────────────

export const refus = (statusCode: number, message: string, plus: object = {}) =>
  new Response(JSON.stringify({ statusCode, message, ...plus }), { status: statusCode });
const CHANGES = 'Quelqu’un a changé les réglages entre-temps. Recharge la page.';

/** Une autre personne règle les forêts pendant que l'on saisit. */
let conflitFait = false;
function conflit(s: ServeurDemo) {
  if (conflitFait) return;
  conflitFait = true;
  s.regles = {
    ...s.regles,
    version: s.regles.version + 1,
    modifieA: Date.now(),
    modifiePar: 'Asuka',
    groupes: s.regles.groupes.map((g) => (g.id === 'forets' ? { ...g, apparitions: [sanglier(3), loup(0.2)] } : g)),
  };
}

const NOMS: Record<string, [string, string]> = {
  sanglier: ['sanglier', 'sangliers'],
  loup_blanc: ['loup blanc', 'loups blancs'],
};
const compter = (n: number, espece: string) => `${n} ${NOMS[espece]![n > 1 ? 1 : 0]}`;
const s_ = (n: number) => (n > 1 ? 's' : '');

/** Résumé de l'ordre, effet sur le serveur, et sa phrase (ou son refus). */
function preparer(
  s: ServeurDemo,
  action: ActionOrdre,
  corps: Record<string, unknown>,
  acteur: string,
): { resume: string; metadata: object; agir: () => [EtatCommande, string] } | null {
  const regler = (suite: Partial<Regles>) => {
    s.regles = { ...s.regles, ...suite, version: s.regles.version + 1, modifieA: Date.now(), modifiePar: acteur };
  };
  const { versionBase } = corps;
  switch (action) {
    case 'pause': {
      const pause = !!corps.pause;
      return {
        resume: pause ? 'Mettre les apparitions en pause' : 'Relancer les apparitions',
        metadata: { pause },
        agir: () => {
          s.pause = pause;
          return ['faite', pause ? 'Apparitions en pause.' : 'Apparitions relancées.'];
        },
      };
    }
    case 'apparaitre': {
      const { espece, nombre, dureeMin, lieu } = corps as { espece: string; nombre: number; dureeMin: number; lieu: Lieu };
      const cible = lieu.type === 'joueur' ? PRESENTS.find(([p]) => uuidDe(p) === lieu.uuid)?.[0] : null;
      const ou = lieu.type === 'joueur' ? `près de ${cible}` : `dans ${lieu.monde}, en ${lieu.x} ${lieu.y ?? '(sol)'} ${lieu.z}`;
      return {
        resume: `Faire apparaître ${compter(nombre, espece)} ${ou}`,
        metadata: {
          espece,
          nombre,
          dureeMin,
          lieu: lieu.type === 'joueur' ? { type: 'joueur', pseudo: cible, distance: lieu.distance } : lieu,
        },
        agir: () => {
          if (total(s, 'staff') + nombre > 16) return ['refusee', 'Limite atteinte : 16 créatures posées par le staff.'];
          if (lieu.type === 'endroit' && Math.abs(lieu.x) > 2_000) {
            return ['refusee', 'Personne n’est près de cet endroit : le terrain n’est pas chargé.'];
          }
          s.especes[espece]!.staff += nombre;
          return ['faite', `${compter(nombre, espece)} posé${s_(nombre)} ${ou}.`];
        },
      };
    }
    case 'retirer': {
      const { espece, origine } = corps as { espece: string | null; origine: 'toutes' | 'auto' | 'staff' };
      return {
        resume: `Retirer ${espece ? `les ${NOMS[espece]![1]}` : 'toutes les créatures'}${
          origine === 'staff'
            ? ` posé${espece ? '' : 'e'}s par le staff`
            : origine === 'auto'
              ? ' des apparitions automatiques'
              : ''
        }`,
        metadata: { espece, origine },
        agir: () => {
          let n = 0;
          for (const [id, e] of Object.entries(s.especes)) {
            if (espece && id !== espece) continue;
            for (const o of ['auto', 'staff'] as const) {
              if (origine !== 'toutes' && origine !== o) continue;
              n += e[o];
              e[o] = 0;
            }
          }
          dernierSouffle = Date.now() + 10 * MIN;
          return ['faite', `${n} créature${s_(n)} retirée${s_(n)}.`];
        },
      };
    }
    case 'plafonds': {
      const { joueur, serveur } = corps as { joueur: number; serveur: number };
      const avant = s.regles.plafonds;
      return {
        resume: `Régler les plafonds : ${joueur} par joueur, ${serveur} sur le serveur`,
        metadata: {
          versionBase,
          changements: [
            { champ: 'Créatures autour d’un joueur', avant: String(avant.joueur), apres: String(joueur) },
            { champ: 'Créatures sur le serveur', avant: String(avant.serveur), apres: String(serveur) },
          ].filter((c) => c.avant !== c.apres),
        },
        agir: () => {
          regler({ plafonds: { joueur, serveur } });
          return ['faite', `Plafonds enregistrés : ${joueur} par joueur, ${serveur} sur le serveur.`];
        },
      };
    }
    case 'mondes': {
      const { mondes, zonesInterdites } = corps as Pick<Regles, 'mondes' | 'zonesInterdites'>;
      const avant = s.regles;
      return {
        resume: `Régler les mondes : ${mondes.length} monde${s_(mondes.length)} autorisé${s_(mondes.length)}, ${zonesInterdites.length} zone${s_(zonesInterdites.length)} interdite${s_(zonesInterdites.length)}`,
        metadata: {
          versionBase,
          changements: [
            { champ: 'Mondes', avant: avant.mondes.join(', '), apres: mondes.join(', ') },
            {
              champ: 'Zones interdites',
              avant: avant.zonesInterdites.map((z) => z.nom).join(', '),
              apres: zonesInterdites.map((z) => z.nom).join(', '),
            },
          ].filter((c) => c.avant !== c.apres),
        },
        agir: () => {
          regler({ mondes, zonesInterdites });
          return ['faite', 'Mondes et zones enregistrés.'];
        },
      };
    }
    case 'regles': {
      const { groupes } = corps as Pick<Regles, 'groupes'>;
      return {
        resume: 'Régler les apparitions : 1 changement',
        metadata: { versionBase },
        agir: () => {
          regler({ groupes });
          return ['faite', `Réglages enregistrés (version ${s.regles.version}).`];
        },
      };
    }
    default:
      return null;
  }
}

function envoyer(id: string, s: ServeurDemo, action: ActionOrdre, corps: Record<string, unknown>, acteur: string) {
  if (action === 'retirer' && corps.espece === null && !corps.confirme) {
    return refus(409, 'Toutes les créatures vont être retirées : confirme pour continuer.', { code: 'CONFIRMATION_REQUISE' });
  }
  if (!enLigne(id)) return refus(409, 'Ce serveur est hors ligne : rien n’est parti.', { code: 'HORS_LIGNE' });
  if (s.installation !== 'oui') {
    return refus(409, 'Créatures n’est pas installé sur ce serveur.', { code: 'NON_INSTALLE' });
  }
  if ('versionBase' in corps && corps.versionBase !== s.regles.version) {
    return refus(409, CHANGES, { code: 'REGLAGES_CHANGES' });
  }
  const ordre = preparer(s, action, corps, acteur);
  if (!ordre) return refus(404, 'Introuvable.');
  const o: OrdreEnvoye = {
    id: crypto.randomUUID(),
    action,
    resume: ordre.resume,
    acteur,
    t: Date.now(),
    etat: 'attente',
    detail: null,
  };
  s.ordres.unshift(o);
  inscrire(acteur, action, id, { id: o.id, resume: o.resume, ...ordre.metadata });
  window.setTimeout(() => (o.etat = 'remise'), 400);
  if (scenario() !== 'muet' && figeA(id) === null) {
    window.setTimeout(() => {
      const perime = 'versionBase' in corps && corps.versionBase !== s.regles.version;
      [o.etat, o.detail] =
        scenario() === 'refus'
          ? ['refusee', 'Les ordres du panel sont coupés sur ce serveur.']
          : perime
            ? ['refusee', CHANGES]
            : ordre.agir();
      inscrire(acteur, 'issue', id, { id: o.id, action, issue: o.etat, detail: o.detail });
    }, 1_100);
  }
  return { id: o.id, action, expireA: o.t + 30 * S };
}

// ── Routes ──────────────────────────────

/** /admin/creatures, /admin/creatures/:serveur et ses ordres. */
export function creaturesDemo(
  methode: string,
  [, , id, quoi]: string[],
  params: URLSearchParams,
  corps: Record<string, unknown> | undefined,
  peut: (capacite: string) => boolean,
  acteur: string,
): unknown {
  const sc = scenario();
  const interdit = refus(403, 'Ton grade n’a pas accès à cette action.');
  if (!peut('creatures.voir')) return interdit;
  if (sc === 'coupure' && Date.now() - OUVERTURE > 8 * S) return new Response('', { status: 502 });
  const raison = sc === 'a_activer' || sc === 'a_refaire' ? (sc as RaisonDoubleAuth) : null;
  if (!id) {
    const liste: ListeServeurs = {
      raison,
      serveurs: sc === 'aucun' ? [] : Object.entries(SERVEURS).map(([x, s]) => ({ id: x, ...presence(x, s) })),
    };
    return liste;
  }
  const s = SERVEURS[id];
  if (!s) return refus(404, 'Serveur introuvable.');

  if (methode === 'POST') {
    const action = quoi as ActionOrdre;
    const voulue = action === 'pause' ? 'voir' : action === 'apparaitre' || action === 'retirer' ? 'poser' : 'regler';
    if (!peut(`creatures.${voulue}`)) return interdit;
    if (raison) {
      return refus(403, 'Active la double authentification pour agir.', { code: 'DOUBLE_AUTH_REQUISE', raison });
    }
    if (sc === 'conflit' && 'versionBase' in (corps ?? {})) conflit(s);
    return envoyer(id, s, action, corps ?? {}, acteur);
  }
  if (quoi === 'ordres') return { ordres: s.ordres.slice(0, Number(params.get('limite') ?? 20)) };

  if (sc === 'conflit' && id === 'dev' && Date.now() - OUVERTURE > 12 * S) conflit(s);
  const arret = figeA(id);
  if (enLigne(id) && arret === null) vivre(s);
  const connu = s.installation === 'oui';
  const empreinte = connu ? `${s.regles.version}-1-${OUVERTURE.toString(36)}` : null;
  const r: ReponseServeur = {
    ...presence(id, s),
    retardMs: arret === null ? 400 : Date.now() - arret,
    etatA: connu ? (enLigne(id) ? (arret ?? Date.now() - 600) : OUVERTURE - 4 * MIN) : null,
    etat: connu ? etatDe(s, peut('creatures.poser')) : null,
    empreinte,
    detail: connu && params.get('empreinte') !== empreinte ? detailDe(s) : null,
    ordres: s.ordres.slice(0, 10).map((o) => ({ ...o })),
  };
  return r;
}
