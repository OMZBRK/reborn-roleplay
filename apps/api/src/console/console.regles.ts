import { Role } from '@prisma/client';
import { RELOAD_TARGETS } from '../files/files.scopes';

/**
 * Console du panel : qui voit quel serveur, qui envoie quelle commande
 * (PANEL_V3 §6.3). Fonctions pures. `RolesGuard` a déjà vérifié
 * `console.voir` ou `console.executer` ; ici, on tranche serveur par serveur et
 * commande par commande.
 *
 * Une entrée de liste est un nom de commande (« kick ») ou un nom suivi de sa
 * sous-commande (« whitelist off ») : elle couvre toute commande qui commence
 * par ces mots. Le nom est comparé sans préfixe de plugin, en minuscules
 * (`minecraft:OP` vaut `op`).
 */

/** Longueur maximale d'une commande, sans la barre oblique. */
export const COMMANDE_LONGUEUR_MAX = 256;

// ──────────────────────────── Listes ────────────────────────────

const MODERATION = ['list', 'say', 'kick', 'tell', 'tps', 'mspt', 'ping'];

/** Rechargements de nos plugins ; ceux des fichiers sont déjà permis au développeur (files.scopes.ts). */
const RECHARGEMENTS = [
  'sc reload',
  'tail reload',
  'etats reload',
  'carte reload',
  'boutique recharger',
  'execution recharger',
  ...Object.values(RELOAD_TARGETS).map((c) => c.command),
];

const DEVELOPPEMENT = [
  ...MODERATION,
  'nexo',
  'combat',
  'spark',
  'version',
  'plugins',
  ...RECHARGEMENTS.filter((c) => !c.startsWith('nexo ')),
];

const CONSTRUCTION = [
  'list',
  'say',
  'tps',
  'time',
  'weather',
  'gamerule',
  'difficulty',
  // Multiverse, sous-commande par sous-commande : `mv dumps` publie le journal
  // brut et server.properties sur un site public.
  'mv list',
  'mv info',
  'mv tp',
  'mv create',
  'mv import',
  'mv load',
  'mv unload',
  'mv modify',
  'mv gamerule',
  'mv setspawn',
  'mv clone',
  'mv regen',
  'mv remove',
  'mv delete',
  'mv confirm',
  'chunky',
  'tp',
  'gamemode',
];

/**
 * Commandes du propriétaire seul. En plus de la fiche : les autres noms des
 * mêmes commandes (`rl`, alias de LuckPerms et d'EssentialsX), les deux autres
 * commandes du jeu qui en font exécuter une (`return run …`,
 * `schedule function …`), sans quoi la réserve se contournerait, et ce qui
 * sort le journal brut ou la mémoire du serveur sans masquage.
 */
export const RESERVEES: readonly string[] = [
  'op',
  'deop',
  'stop',
  'restart',
  'reload',
  'rl',
  'execute',
  'function',
  'return',
  'schedule',
  'sudo',
  'esudo',
  'lp',
  'luckperms',
  'perm',
  'perms',
  'permission',
  'permissions',
  'whitelist off',
  'ban-ip',
  'banip',
  'ebanip',
  'tempbanip',
  'etempbanip',
  'pardon-ip',
  'pardonip',
  'epardonip',
  'unbanip',
  'eunbanip',
  'plugman',
  'save-off',
  // Publiés sur un site public : journal, server.properties, réglages.
  'mv dumps',
  'nexo dumplog',
  'essentials dump',
  'eessentials dump',
  'ess dump',
  'eess dump',
  'essversion dump',
  // Toute la mémoire du serveur sur son disque.
  'spark heapdump',
  'paper heap',
  // Lancer un sort ou une compétence, qui peut porter une commande de console.
  'c',
  'cast',
  'ms cast',
  'magicspells cast',
  'mm cast',
  'mm test',
  'mythicmobs cast',
  'mythicmobs test',
  // Joue une fonction du jeu, comme `function`.
  'debug function',
];

/**
 * Commandes cachées dans une autre : bloc ou wagonnet de commande, sa clé
 * `Command`, texte cliquable ou boîte de dialogue qui fait lancer une commande,
 * et les échappements qui écriraient ces mots autrement. Réservées au
 * propriétaire. Même motif côté plugin (ReglesCommande.java), mêmes essais.
 */
const MOTIF_CACHEE =
  /command_?block|run_?command|click_?event|[\s{,"'.]command["']?\s*[:=]/i;
/** `\x`, `\u`, `\U`, `\N` : un caractère écrit par son code. `\n` reste permis. */
const MOTIF_ECHAPPEMENT = /\\[xuUN]/;
/** Un bloc de commande déjà posé se réécrit par `data`. */
const MOTIF_DATA_COMMANDE = /[\s.{,"']command(?:["'\s]|$)/i;
/** Du texte montré tel quel : rien n'y est lancé. */
const TEXTE_SEUL = ['say', 'tell', 'msg', 'w', 'me'];

function cacheUneCommande({ commande, mots }: CommandeNormalisee): boolean {
  if (TEXTE_SEUL.includes(mots[0])) return false;
  return (
    MOTIF_CACHEE.test(commande) ||
    MOTIF_ECHAPPEMENT.test(commande) ||
    (mots[0] === 'data' && MOTIF_DATA_COMMANDE.test(commande))
  );
}

/** Commandes à confirmer, en plus de celles qui visent tout le monde. */
export const SENSIBLES: readonly string[] = [
  'stop',
  'restart',
  'reload',
  'rl',
  'purpur reload',
  'paper reload',
  'spigot reload',
  'kill',
  'ekill',
  'ban',
  'eban',
  'tempban',
  'etempban',
  'kickall',
  'ekickall',
  // Vider un inventaire.
  'clear',
  'eclear',
  'ci',
  'eci',
  'clean',
  'eclean',
  'clearinvent',
  'eclearinvent',
  'clearinventory',
  'eclearinventory',
  // Tuer les entités d'un monde.
  'remove',
  'eremove',
  'butcher',
  'ebutcher',
  'killall',
  'ekillall',
  'mobkill',
  'emobkill',
  'nuke',
  'enuke',
  'tpall',
  'etpall',
  'mv delete',
  'mv remove',
  'mv regen',
  'mvdelete',
  'mvremove',
  'mvregen',
];

/**
 * Vise tout le monde : `@a`, `@e[type=…]`, un autre sélecteur dont `limit` est
 * réglé (`@r[limit=99]`), ou `*` seul, qui veut dire « tous » pour EssentialsX.
 */
const MOTIF_TOUT_LE_MONDE =
  /@[ae](?![a-z0-9_])|@[prn]\[.*limit["']?\s*=|(?:^|\s)\*{1,2}(?:\s|$)/i;

// ──────────────────────────── Table des grades ────────────────────────────

interface RegleGrade {
  /** null = tous les serveurs. */
  serveurs: readonly string[] | null;
  /** null = toutes les commandes. */
  commandes: readonly string[] | null;
  /** Le grade envoie aussi les commandes réservées. */
  reservees?: true;
}

/** Un grade absent ne voit aucun serveur. */
const REGLES: Partial<Record<Role, RegleGrade>> = {
  [Role.OWNER]: { serveurs: null, commandes: null, reservees: true },
  [Role.ADMIN]: { serveurs: null, commandes: null },
  [Role.RESPONSABLE]: { serveurs: ['dev', 'prod'], commandes: MODERATION },
  [Role.MODERATOR]: { serveurs: ['dev', 'prod'], commandes: MODERATION },
  [Role.DEVELOPPEUR]: { serveurs: ['dev'], commandes: DEVELOPPEMENT },
  [Role.BUILDER]: { serveurs: ['build'], commandes: CONSTRUCTION },
};

/** Le grade voit-il la console de ce serveur ? */
export function voitServeur(role: Role, serveur: string): boolean {
  const regle = REGLES[role];
  if (!regle) return false;
  return regle.serveurs === null || regle.serveurs.includes(serveur);
}

// ──────────────────────────── Commande ────────────────────────────

/** Caractères de contrôle, de mise en forme invisibles, fins de ligne, moitiés de caractère. */
const MOTIF_INTERDIT = /[\p{Cc}\p{Cf}\p{Cs}\p{Zl}\p{Zp}]/u;
const MOTIF_NOM = /^[\p{L}\p{N}_.?+-]+$/u;

export interface CommandeNormalisee {
  /** Texte envoyé au serveur : c'est celui qui est jugé, au caractère près. */
  commande: string;
  /** Mots en minuscules, le nom sans préfixe de plugin. */
  mots: string[];
}

/**
 * Remet une saisie en forme : barres obliques et espaces du début retirés,
 * espaces insécables ramenés à des espaces simples, nom en minuscules. Rend un
 * message d'erreur si ce n'est pas une commande d'une ligne.
 */
export function normaliserCommande(brut: string): CommandeNormalisee | string {
  if (MOTIF_INTERDIT.test(brut)) {
    return 'Une commande tient sur une seule ligne, sans caractère invisible.';
  }
  const propre = brut
    .replace(/\s/g, ' ')
    .replace(/^[ /]+/, '')
    .trimEnd();
  if (!propre) return 'Écris une commande.';
  if (propre.length > COMMANDE_LONGUEUR_MAX) {
    return `Commande trop longue : ${COMMANDE_LONGUEUR_MAX} caractères au plus.`;
  }
  const [premier, ...suite] = propre.split(' ');
  const complet = premier.toLowerCase();
  const nom = complet.slice(complet.lastIndexOf(':') + 1);
  if (!MOTIF_NOM.test(nom)) return `« ${premier} » n'est pas une commande.`;
  return {
    commande: complet + propre.slice(premier.length),
    mots: [nom, ...suite.filter(Boolean).map((m) => m.toLowerCase())],
  };
}

function correspond(mots: readonly string[], liste: readonly string[]) {
  return liste.some((entree) =>
    entree.split(' ').every((mot, i) => mots[i] === mot),
  );
}

export type Jugement =
  | {
      ok: true;
      /** Commande à envoyer, normalisée. */
      commande: string;
      /** Sensible : à confirmer avant l'envoi. */
      confirmation: boolean;
    }
  /** Mal écrite. */
  | { ok: false; motif: 'invalide'; message: string }
  /** Interdite à ce grade ou à ce serveur. */
  | { ok: false; motif: 'refusee'; commande: string; message: string };

/** Ce grade peut-il envoyer cette commande à ce serveur ? */
export function jugerCommande(
  role: Role,
  serveur: string,
  brut: string,
): Jugement {
  const lue = normaliserCommande(brut);
  if (typeof lue === 'string') {
    return { ok: false, motif: 'invalide', message: lue };
  }
  const { commande, mots } = lue;
  const refus = (message: string): Jugement => ({
    ok: false,
    motif: 'refusee',
    commande,
    message,
  });
  const regle = REGLES[role];
  if (!regle || !voitServeur(role, serveur)) {
    return refus('Ton grade n’envoie pas de commande à ce serveur.');
  }
  if (regle.commandes && !correspond(mots, regle.commandes)) {
    return refus(
      `« ${mots[0]} » n’est pas permise à ton grade. Commandes permises : ${regle.commandes.join(', ')}.`,
    );
  }
  if (!regle.reservees && correspond(mots, RESERVEES)) {
    return refus(`« ${mots[0]} » est réservée au propriétaire.`);
  }
  if (!regle.reservees && cacheUneCommande(lue)) {
    return refus(
      'Cette commande peut en faire lancer une autre : elle est réservée au propriétaire.',
    );
  }
  return {
    ok: true,
    commande,
    confirmation:
      correspond(mots, SENSIBLES) || MOTIF_TOUT_LE_MONDE.test(commande),
  };
}

// ──────────────────────────── Commandes proposées ────────────────────────────

export interface CommandeProposee {
  commande: string;
  /** Ce qu'elle fait, en quelques mots. */
  aide: string;
  /** Ce qu'il reste à écrire ; null : elle part telle quelle. */
  argument: string | null;
}

/** [ce qu'elle fait, ce qu'il reste à écrire] pour chaque commande des listes. */
const AIDES: Record<string, [aide: string, argument?: string]> = {
  list: ['Voir qui est connecté'],
  say: ['Écrire à tout le serveur', '<message>'],
  kick: ['Expulser un joueur', '<joueur> <motif>'],
  tell: ['Écrire à un joueur', '<joueur> <message>'],
  tps: ['Voir la fluidité du serveur'],
  mspt: ['Voir le temps de calcul par tick'],
  ping: ['Voir la latence d’un joueur', '<joueur>'],
  nexo: ['Gérer les objets Nexo', 'reload'],
  combat: ['Régler le combat', 'reload'],
  spark: ['Mesurer les performances', 'tps'],
  version: ['Voir la version du serveur ou d’un plugin'],
  plugins: ['Voir les plugins chargés'],
  'sc reload': ['Recharger ShinobiCore'],
  'tail reload': ['Recharger ShinobiTail'],
  'etats reload': ['Recharger les états'],
  'carte reload': ['Recharger les lieux de la carte'],
  'boutique recharger': ['Recharger le catalogue des boutiques'],
  'execution recharger': ['Recharger les exécutions'],
  'creator reload': ['Recharger le créateur de personnage'],
  'ms reload': ['Recharger MagicSpells'],
  'mm reload': ['Recharger MythicMobs'],
  'meg reload': ['Recharger ModelEngine'],
  'playemote reload': ['Recharger les emotes'],
  'sa reload': ['Recharger les techniques'],
  time: ['Changer l’heure', 'set day'],
  weather: ['Changer la météo', 'clear'],
  gamerule: ['Changer une règle du jeu', '<règle> <valeur>'],
  difficulty: ['Changer la difficulté', 'peaceful'],
  'mv list': ['Voir les mondes'],
  'mv info': ['Voir les réglages d’un monde', '<monde>'],
  'mv tp': ['Envoyer un joueur dans un monde', '<joueur> <monde>'],
  'mv create': ['Créer un monde', '<monde> <normal|nether|the_end>'],
  'mv import': ['Ajouter un monde déjà sur le disque', '<monde> <normal>'],
  'mv load': ['Charger un monde', '<monde>'],
  'mv unload': ['Décharger un monde', '<monde>'],
  'mv modify': ['Régler un monde', '<monde> set <réglage> <valeur>'],
  'mv gamerule': ['Régler les règles d’un monde', 'list <monde>'],
  'mv setspawn': ['Placer l’apparition d’un monde', '<monde>:<x>,<y>,<z>'],
  'mv clone': ['Copier un monde', '<monde> <copie>'],
  'mv regen': ['Refaire un monde à neuf', '<monde>'],
  'mv remove': ['Retirer un monde de la liste, sans l’effacer', '<monde>'],
  'mv delete': ['Effacer un monde du disque', '<monde>'],
  'mv confirm': ['Confirmer la dernière demande de Multiverse', '<code>'],
  chunky: ['Générer le terrain à l’avance', 'progress'],
  tp: ['Téléporter un joueur', '<joueur> <x> <y> <z>'],
  gamemode: ['Changer le mode de jeu', 'creative <joueur>'],
};

/**
 * Commandes à proposer sous la saisie. Un grade qui les a toutes reçoit celles
 * des autres grades de ce serveur : une aide, pas une limite.
 */
export function commandesProposees(
  role: Role,
  serveur: string,
): CommandeProposee[] {
  if (!voitServeur(role, serveur)) return [];
  const noms =
    REGLES[role]?.commandes ??
    Object.values(REGLES)
      .filter((r) => r.serveurs?.includes(serveur))
      .flatMap((r) => r.commandes ?? []);
  return [...new Set(noms)].map((commande) => ({
    commande,
    aide: AIDES[commande]?.[0] ?? '',
    argument: AIDES[commande]?.[1] ?? null,
  }));
}
