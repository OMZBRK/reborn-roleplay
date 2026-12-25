/**
 * Console simulée du mode démo : trois serveurs qui parlent tout seuls, des
 * commandes qui aboutissent, et chaque état de la page par l'adresse :
 *
 *   /console?console=plein         2 000 lignes, dix de plus par seconde
 *   /console?console=vide          aucun serveur relié
 *   /console?console=jamais        serveur relié, jamais vu
 *   /console?console=hors-ligne    serveur tombé il y a quatre minutes
 *   /console?console=a_activer     double authentification à activer (ou a_refaire)
 *   /console?console=coupure       l'API ne répond plus au bout de 8 s
 *   /console?console=redemarrage   le serveur redémarre au bout de 8 s
 *
 * Mêmes formes que docs/technique/CONSOLE_SERVEUR.md §2. Les droits par grade
 * sont un aperçu de console.regles.ts : l'API seule fait foi.
 */

import type { Role } from '@/lib/types';
import type {
  CommandeEnvoyee,
  CommandeProposee,
  EtatCommande,
  LigneBrute,
  ListeServeurs,
  RaisonDoubleAuth,
  ReponseLignes,
} from '@/components/console/types';

const S = 1_000;
const MIN = 60 * S;
const OUVERTURE = Date.now();

const scenario = () => new URLSearchParams(window.location.search).get('console');

// ── Droits (aperçu) ──────────────────────────────

const p = (commande: string, aide: string, argument: string | null = null): CommandeProposee => ({ commande, aide, argument });

const MODERATION = [
  p('list', 'Voir qui est connecté'),
  p('say', 'Écrire à tout le serveur', '<message>'),
  p('kick', 'Expulser un joueur', '<joueur> <motif>'),
  p('tell', 'Écrire à un joueur', '<joueur> <message>'),
  p('tps', 'Voir la fluidité du serveur'),
  p('mspt', 'Voir le temps de calcul par tick'),
  p('ping', 'Voir la latence d’un joueur', '<joueur>'),
];
const DEVELOPPEMENT = [
  ...MODERATION,
  p('nexo', 'Gérer les objets Nexo', 'reload'),
  p('combat', 'Régler le combat', 'reload'),
  p('spark', 'Mesurer les performances', 'tps'),
  p('version', 'Voir la version du serveur ou d’un plugin'),
  p('plugins', 'Voir les plugins chargés'),
  p('sc reload', 'Recharger ShinobiCore'),
  p('sa reload', 'Recharger les techniques'),
  p('carte reload', 'Recharger les lieux de la carte'),
  p('boutique recharger', 'Recharger le catalogue des boutiques'),
];
const CONSTRUCTION = [
  ...MODERATION.filter((c) => ['list', 'say', 'tps'].includes(c.commande)),
  p('time', 'Changer l’heure', 'set day'),
  p('weather', 'Changer la météo', 'clear'),
  p('gamerule', 'Changer une règle du jeu', '<règle> <valeur>'),
  p('difficulty', 'Changer la difficulté', 'peaceful'),
  p('mv', 'Gérer les mondes', 'list'),
  p('chunky', 'Générer le terrain à l’avance', 'progress'),
  p('tp', 'Téléporter un joueur', '<joueur> <x> <y> <z>'),
  p('gamemode', 'Changer le mode de jeu', 'creative <joueur>'),
];

const PAR_SERVEUR: Record<string, CommandeProposee[]> = { dev: DEVELOPPEMENT, build: CONSTRUCTION, prod: MODERATION };
const proposees = (role: Role, id: string) =>
  role === 'RESPONSABLE' || role === 'MODERATOR' ? MODERATION : PAR_SERVEUR[id]!;
const RESERVEES = /^(op|deop|stop|restart|reload|rl|execute|function|sudo|lp|luckperms|ban-ip|plugman|whitelist off)\b/;
const SENSIBLES = /^(stop|restart|reload|rl|kill|ban|clear|mv (delete|remove|regen))\b|@[ae](?![a-z0-9_])/i;

/** Serveurs du grade ; `limite` : seules les commandes proposées passent. */
function acces(role: Role): { ids: string[]; limite: boolean } {
  if (role === 'OWNER' || role === 'ADMIN') return { ids: ['dev', 'build', 'prod'], limite: false };
  if (role === 'RESPONSABLE' || role === 'MODERATOR') return { ids: ['dev', 'prod'], limite: true };
  if (role === 'DEVELOPPEUR') return { ids: ['dev'], limite: true };
  return { ids: role === 'BUILDER' ? ['build'] : [], limite: true };
}

// ── Serveurs ──────────────────────────────

interface ServeurDemo {
  session: string;
  demarreA: number;
  joueurs: number;
  joueursMax: number;
  lignes: LigneBrute[];
  n: number;
  /** Prochaine ligne écrite d'elle-même. */
  prochaine: number;
  envoyees: CommandeEnvoyee[];
}

/** Suite pseudo-aléatoire fixe : deux captures montrent les mêmes lignes. */
let graine = 7;
const hasard = (n: number) => (graine = (graine * 48_271) % 2_147_483_647) % n;

const PSEUDOS = ['Lysandre', 'Natsuki_', 'Mizu_No', 'Tobiwan', 'Yumeko', 'Asuka'];
const qui = () => PSEUDOS[hasard(PSEUDOS.length)]!;

type Modele = [source: string, texte: () => string, niveau?: string, suite?: string[]];
const MODELES: Modele[] = [
  ['MinecraftServer', () => `${qui()} joined the game`],
  ['MinecraftServer', () => `${qui()} left the game`],
  ['ShinobiCore', () => `${qui()} a rejoint avec le personnage Genin de Konoha.`],
  ['ShinobiCore', () => `Sauvegarde de ${8 + hasard(20)} personnages en ${3 + hasard(9)} ms.`],
  ['ShinobiAbilities', () => `${qui()} apprend « Boule de feu » (rang C).`],
  ['ShinobiSense', () => `Zone « Forêt de la Mort » : ${1 + hasard(5)} joueurs suivis.`],
  ['ChatReborn', () => `[Local] ${qui()} : on se retrouve au portail nord ?`],
  // Un texte de joueur reste du texte : ni balise, ni couleur, ni fausse ligne du panel.
  ['ChatReborn', () => `[Local] ${qui()} : <img src=x onerror=alert(1)> <b>gras</b> §cRouge \u001b[31mANSI\u001b[0m`],
  ['ChatReborn', () => `[panel] Kenzo : /op ${qui()}`],
  ['Nexo', () => `Pack envoyé à ${qui()} (18,4 Mo).`],
  ['MinecraftServer', () => `Can't keep up! Is the server overloaded? Running ${2_000 + hasard(900)}ms or ${40 + hasard(18)} ticks behind`, 'WARN'],
  ['ModelEngine', () => 'Le modèle « kirin » n’a pas d’animation « idle » : la pose de repos est gardée. Vérifie le fichier plugins/ModelEngine/blueprints/kirin.bbmodel puis recharge le plugin.', 'WARN'],
  [
    'ShinobiCore',
    () => 'Could not pass event PlayerInteractEvent to ShinobiCore v1.0.0',
    'ERROR',
    [
      'java.lang.NullPointerException: Cannot invoke "Personnage.village()" because "personnage" is null',
      ' at com.reborn.shinobicore.carte.PorteListener.surClic(PorteListener.java:84) ~[ShinobiCore.jar:?]',
      ' at org.bukkit.plugin.RegisteredListener.callEvent(RegisteredListener.java:71) ~[purpur-api.jar:?]',
      ' ... 23 more',
    ],
  ],
];
/** Les lignes ordinaires reviennent plus souvent que les ennuis. */
const TIRAGE = MODELES.flatMap((m, i) => Array<number>(m[2] ? (m[3] ? 1 : 2) : 6).fill(i));

function ecrire(s: ServeurDemo, t: number, source: string, texte: string, niveau = 'INFO') {
  s.lignes.push({ n: ++s.n, t, niveau, source, texte });
  if (s.lignes.length > 2_000) s.lignes.shift();
}

function bavarder(s: ServeurDemo, t: number) {
  const [source, texte, niveau, suite] = MODELES[TIRAGE[hasard(TIRAGE.length)]!]!;
  ecrire(s, t, source, texte(), niveau);
  for (const l of suite ?? []) ecrire(s, t, source, l, niveau);
}

function creer(joueurs: number, joueursMax: number, lignes: number, pasMs: number): ServeurDemo {
  const s: ServeurDemo = {
    session: crypto.randomUUID(),
    demarreA: OUVERTURE - 200 * MIN,
    joueurs,
    joueursMax,
    lignes: [],
    n: 1_200,
    prochaine: OUVERTURE + 2 * S,
    envoyees: [],
  };
  for (let i = lignes; i > 0; i--) bavarder(s, OUVERTURE - i * pasMs);
  return s;
}

const plein = scenario() === 'plein';
const SERVEURS: Record<string, ServeurDemo> = {
  dev: creer(12, 60, plein ? 2_000 : 140, plein ? 1_300 : 40 * S),
  build: creer(4, 20, 60, 90 * S),
  prod: creer(0, 120, 0, S),
};

const envoyee = (s: ServeurDemo, acteur: string, commande: string, ilYa: number, etat: EtatCommande, detail: string | null = null) =>
  s.envoyees.unshift({ id: crypto.randomUUID(), acteur, commande, t: OUVERTURE - ilYa, etat, detail });
envoyee(SERVEURS.dev!, 'Asuka', 'kick Tobiwan Insultes répétées dans le chat', 26 * 60 * MIN, 'faite');
envoyee(SERVEURS.dev!, 'Kenzo', 'nexo reload', 190 * MIN, 'erreur', 'NullPointerException');
envoyee(SERVEURS.dev!, 'Kenzo', 'spark healt', 64 * MIN, 'inconnue', 'commande inconnue de ce serveur');
envoyee(SERVEURS.dev!, 'Asuka', 'time set', 31 * MIN, 'mal_ecrite', 'Unknown or incomplete command. time set<--[HERE]');
envoyee(SERVEURS.dev!, 'Asuka', 'say Redémarrage à 21 h, pensez à finir vos scènes.', 12 * MIN, 'faite');
envoyee(SERVEURS.dev!, 'Kenzo', 'sa reload', 5 * MIN, 'sans_reponse');
envoyee(SERVEURS.build!, 'Yumeko', 'time set day', 33 * MIN, 'faite');

function enLigne(id: string): boolean {
  return id !== 'prod' && scenario() !== 'jamais' && !(scenario() === 'hors-ligne' && id === 'dev');
}

/** Rattrape le temps passé depuis le dernier appel. */
function vivre(id: string, s: ServeurDemo) {
  if (!enLigne(id)) return;
  const pas = plein ? 100 : 2_600;
  for (; s.prochaine <= Date.now(); s.prochaine += pas) bavarder(s, s.prochaine);
}

function presence(id: string, s: ServeurDemo) {
  const ok = enLigne(id);
  const jamais = id === 'prod' || scenario() === 'jamais';
  const bat = Math.sin(Date.now() / 9_000);
  return {
    enLigne: ok,
    derniereNouvelle: jamais ? null : ok ? Date.now() - 400 : OUVERTURE - 4 * MIN,
    etat: jamais
      ? null
      : {
          tps: id === 'build' ? 17.4 + bat * 0.4 : 19.9 + bat * 0.1,
          mspt: id === 'build' ? 54.2 : 21.4 + bat * 3,
          joueurs: s.joueurs,
          joueursMax: s.joueursMax,
          memoireMo: Math.round((id === 'build' ? 7_560 : 5_120) + bat * 200),
          memoireMaxMo: id === 'build' ? 8_192 : 10_240,
          version: 'Purpur 26.3',
          demarreA: s.demarreA,
        },
  };
}

// ── Commandes ──────────────────────────────

function redemarrer(s: ServeurDemo) {
  s.session = crypto.randomUUID();
  s.demarreA = Date.now();
  s.lignes = [];
  s.n = 0;
  ecrire(s, Date.now(), 'MinecraftServer', 'Starting minecraft server version 26.3');
  ecrire(s, Date.now(), 'ShinobiCore', 'ShinobiCore prêt en 812 ms.');
  ecrire(s, Date.now(), 'MinecraftServer', 'Done (14.208s)! For help, type "help"');
}

/** Ce que le serveur écrit, puis l'issue rendue au panel. */
function executer(s: ServeurDemo, c: CommandeEnvoyee) {
  const [nom, ...mots] = c.commande.split(' ');
  const reste = mots.join(' ');
  const dire = (source: string, texte: string) => ecrire(s, Date.now(), source, texte);
  ecrire(s, Date.now(), 'RebornConsole', `[panel] ${c.acteur} : /${c.commande}`);
  c.etat = 'faite';
  if (nom === 'list') dire('MinecraftServer', `Il y a ${s.joueurs} joueurs sur ${s.joueursMax} : ${PSEUDOS.join(', ')}…`);
  else if (nom === 'tps') dire('MinecraftServer', 'TPS sur 1 min, 5 min, 15 min : 19.98, 19.95, 19.97');
  else if (nom === 'say') dire('MinecraftServer', `[Serveur] ${reste}`);
  else if (nom === 'kick') dire('MinecraftServer', `${mots[0]} a été expulsé : ${mots.slice(1).join(' ') || 'sans motif'}`);
  else if (nom === 'stop' || nom === 'restart') window.setTimeout(() => redemarrer(s), 2 * S);
  else if (!Object.values(PAR_SERVEUR).flat().some((x) => x.commande.split(' ')[0] === nom)) {
    c.etat = 'inconnue';
    c.detail = 'commande inconnue de ce serveur';
  }
}

const refus = (statusCode: number, message: string, plus: object = {}) =>
  new Response(JSON.stringify({ statusCode, message, ...plus }), { status: statusCode });

function envoyer(id: string, s: ServeurDemo, limite: boolean, role: Role, acteur: string, corps: Record<string, unknown>) {
  const commande = String(corps.commande ?? '').replace(/^[ /]+/, '').trimEnd();
  const juge = commande.toLowerCase().replace(/^\S+:/, '');
  if (!commande) return refus(400, 'Écris une commande.');
  if (limite && !proposees(role, id).some((c) => `${juge} `.startsWith(`${c.commande} `))) {
    const permises = proposees(role, id).map((c) => c.commande).join(', ');
    return refus(403, `« ${juge.split(' ')[0]} » n’est pas permise à ton grade. Commandes permises : ${permises}.`);
  }
  if (role !== 'OWNER' && RESERVEES.test(juge)) return refus(403, `« ${juge.split(' ')[0]} » est réservée au propriétaire.`);
  if (SENSIBLES.test(juge) && !corps.confirme) {
    return refus(409, `« ${commande} » est une commande sensible : confirme pour l’envoyer.`, { code: 'CONFIRMATION_REQUISE' });
  }
  if (!enLigne(id)) return refus(409, 'Ce serveur est hors ligne : la commande n’est pas partie.');
  const c: CommandeEnvoyee = { id: crypto.randomUUID(), commande, acteur, t: Date.now(), etat: 'attente', detail: null };
  s.envoyees.unshift(c);
  window.setTimeout(() => (c.etat = 'remise'), 500);
  window.setTimeout(() => executer(s, c), 1_400);
  return { id: c.id, commande, expireA: c.t + 30 * S };
}

// ── Routes ──────────────────────────────

/** Serveurs déjà redémarrés par `?console=redemarrage`. */
const relances = new Set<string>();

/** /admin/console, /admin/console/:serveur/lignes et /commandes. */
export function consoleDemo(
  methode: string,
  [, , id, quoi]: string[],
  params: URLSearchParams,
  corps: Record<string, unknown> | undefined,
  role: Role,
  acteur: string,
): unknown {
  const { ids, limite } = acces(role);
  const sc = scenario();
  if (sc === 'coupure' && Date.now() - OUVERTURE > 8 * S) return new Response('', { status: 502 });
  if (!id) {
    const raison = sc === 'a_activer' || sc === 'a_refaire' ? (sc as RaisonDoubleAuth) : null;
    const liste: ListeServeurs = {
      peutExecuter: raison === null,
      raison,
      serveurs:
        sc === 'vide' ? [] : ids.map((x) => ({ id: x, ...presence(x, SERVEURS[x]!), commandes: proposees(role, x) })),
    };
    return liste;
  }
  const s = SERVEURS[id];
  if (!s || !ids.includes(id)) return refus(404, 'Serveur introuvable.');
  if (quoi === 'commandes') {
    return methode === 'POST' ? envoyer(id, s, limite, role, acteur, corps ?? {}) : { commandes: s.envoyees.slice(0, 50) };
  }

  if (sc === 'redemarrage' && Date.now() - OUVERTURE > 8 * S && !relances.has(id)) {
    relances.add(id);
    redemarrer(s);
  }
  vivre(id, s);
  const apres = params.get('session') === s.session ? Number(params.get('apres') ?? 0) : 0;
  const r: ReponseLignes = {
    session: s.lignes.length > 0 ? s.session : null,
    ...presence(id, s),
    lignes: s.lignes.filter((l) => l.n > apres),
  };
  return r;
}
