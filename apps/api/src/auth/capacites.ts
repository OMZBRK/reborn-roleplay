import { Role, TicketCategory } from '@prisma/client';
import { ecritureFichiersPour, zonesFichiersPour } from '../files/files.scopes';

/**
 * Capacités du panel staff (PANEL_V2 §3.3, validé le 25/10 ; grades de l'équipe
 * et console : PANEL_V3 §5 et §6.3).
 *
 * Le rang linéaire de `RolesGuard` donnait aux grades de modération des outils
 * de développeur (Recruteur et Modérateur passaient la garde des techniques)
 * et aux grades techniques des données joueurs. On raisonne désormais en
 * capacités : une table explicite, NON hiérarchique, grade par grade.
 *
 * L'API renvoie la liste au panel (`GET /v1/auth/me`, champ `capacites`) et
 * les routes concernées l'exigent (`@ExigeCapacite`). Le panel ne recopie ni
 * les rangs ni cette table : il lit la liste.
 *
 * Exigence de l'utilisateur (25/10) : les développeurs et modélisateurs
 * gardent TOUS leurs accès de création (fichiers du serveur, modèles,
 * techniques pour le développeur). Seuls les accès hors de leur métier sont
 * revus : fiches joueurs, IP, tickets autres que « Bug ».
 *
 * Un grade nouveau n'a RIEN par défaut : ni son rang ni sa famille n'ouvrent
 * quoi que ce soit, chaque accès s'écrit dans la table.
 *
 * Network (Q13) : une capacité pourra porter un `serverId` à l'arrivée d'un
 * deuxième serveur (`tickets.traiter@reborn`) ; rien à coder avant le lot L9.
 */

/**
 * Ordre des grades, du joueur au propriétaire : la SEULE liste de rangs de
 * l'API. Le rang ne sert qu'à « on ne touche ni à son niveau ni au-dessus »
 * (RoleService), à la porte de la beta et à la prise d'un dossier depuis
 * Discord ; les accès au panel viennent de la table ci-dessous.
 */
export const ORDRE_GRADES: readonly Role[] = [
  Role.PLAYER,
  Role.WHITELISTED,
  Role.TESTEUR,
  Role.BUILDER,
  Role.GRAPHISTE,
  Role.SCENARISTE,
  Role.COMMUNITY_MANAGER,
  Role.ANIMATEUR,
  Role.GAME_DESIGNER,
  Role.HELPER,
  Role.MODELISATEUR,
  Role.DEVELOPPEUR,
  Role.WHITELIST_REVIEWER,
  Role.MODERATOR,
  Role.RESPONSABLE,
  Role.ADMIN,
  Role.OWNER,
];

/** Rang d'un grade dans ORDRE_GRADES. */
export function rangGrade(role: Role): number {
  return ORDRE_GRADES.indexOf(role);
}

/** Vrai si le grade est `min` ou au-dessus. */
export function auMoins(role: Role, min: Role): boolean {
  return rangGrade(role) >= rangGrade(min);
}

/** Libellés français des grades, à un seul endroit côté API. */
export const LIBELLES_GRADES: Record<Role, string> = {
  [Role.PLAYER]: 'Joueur',
  [Role.WHITELISTED]: 'Whitelisté',
  [Role.TESTEUR]: 'Testeur',
  [Role.BUILDER]: 'Builder',
  [Role.GRAPHISTE]: 'Graphiste',
  [Role.SCENARISTE]: 'Scénariste',
  [Role.COMMUNITY_MANAGER]: 'Community manager',
  [Role.ANIMATEUR]: 'Animateur',
  [Role.GAME_DESIGNER]: 'Game designer',
  [Role.HELPER]: 'Helper',
  [Role.MODELISATEUR]: 'Modélisateur',
  [Role.DEVELOPPEUR]: 'Développeur',
  [Role.WHITELIST_REVIEWER]: 'Recruteur',
  [Role.MODERATOR]: 'Modérateur',
  [Role.RESPONSABLE]: 'Responsable',
  [Role.ADMIN]: 'Administrateur',
  [Role.OWNER]: 'Propriétaire',
};

// ── Groupes de grades (lisibilité de la table) ─────────────────────────────

/** Toute l'équipe, du testeur au propriétaire. */
const STAFF: readonly Role[] = [
  Role.TESTEUR,
  Role.BUILDER,
  Role.GRAPHISTE,
  Role.SCENARISTE,
  Role.COMMUNITY_MANAGER,
  Role.ANIMATEUR,
  Role.GAME_DESIGNER,
  Role.HELPER,
  Role.MODELISATEUR,
  Role.DEVELOPPEUR,
  Role.WHITELIST_REVIEWER,
  Role.MODERATOR,
  Role.RESPONSABLE,
  Role.ADMIN,
  Role.OWNER,
];
const DIRECTION: readonly Role[] = [Role.ADMIN, Role.OWNER];
const RESPONSABLE_ET_PLUS: readonly Role[] = [Role.RESPONSABLE, ...DIRECTION];
const MODERATEUR_ET_PLUS: readonly Role[] = [
  Role.MODERATOR,
  ...RESPONSABLE_ET_PLUS,
];
/** Relecture des candidatures et douane. */
const RECRUTEMENT: readonly Role[] = [
  Role.WHITELIST_REVIEWER,
  ...MODERATEUR_ET_PLUS,
];
/** Staff au contact des joueurs (sans les grades techniques). */
const MODERATION: readonly Role[] = [Role.HELPER, ...RECRUTEMENT];
/** Console du serveur : quel serveur et quelles commandes, console.regles.ts (PANEL_V3 §6.3). */
const CONSOLE: readonly Role[] = [
  Role.BUILDER,
  Role.DEVELOPPEUR,
  ...MODERATEUR_ET_PLUS,
];

/**
 * Table des capacités fixes. Les capacités `fichiers.*` n'y sont pas : elles
 * sont déduites de la carte des droits fichiers (files.scopes.ts).
 */
const TABLE = {
  /** Se connecter au panel staff ; vaut aussi « membre de l'équipe » (jeu, launcher). */
  'panel.acceder': STAFF,

  // Pilotage (STATISTIQUES Q6)
  /** Pilotage › Maintenant et Staff ; compteurs de l'accueil. */
  'pilotage.voir': STAFF,
  /** Pilotage › Activité, Recrutement, Économie. */
  'pilotage.analyses': [
    Role.COMMUNITY_MANAGER,
    Role.GAME_DESIGNER,
    ...MODERATEUR_ET_PLUS,
  ],
  'pilotage.demographie': DIRECTION,
  'pilotage.revenus': [Role.OWNER],

  // Équipe
  /** Page Équipe et grades : membres, double authentification, table des accès. */
  'equipe.voir': MODERATEUR_ET_PLUS,
  /** Changer le grade d'un compte (garde-fous dans RoleService). */
  'grades.changer': DIRECTION,

  // Joueurs
  /** Liste et fiche joueur, sans l'onglet Sécurité. */
  'joueurs.voir': [Role.ANIMATEUR, ...MODERATION],
  /** IP et pays de connexion d'un joueur : lecture à la demande, journalisée. */
  'joueurs.ip': DIRECTION,

  // Candidatures
  /** Relire les écrits : liste, fiche, voix, décisions, échanges, prise en charge. */
  'candidatures.relire': RECRUTEMENT,
  /** Remettre une candidature à zéro. */
  'candidatures.reinitialiser': DIRECTION,
  /** Planifier et tenir les séances de douane, anciens créneaux d'oral. */
  'douane.organiser': RECRUTEMENT,
  /** Être examinateur d'une séance (Poste de garde en jeu). */
  'douane.examiner': RECRUTEMENT,

  // Modération
  /** Tickets de toutes catégories. */
  'tickets.traiter': MODERATION,
  /** Tickets de catégorie « Bug » (testeur, game designer, développeur n'ont que ceux-là). */
  'tickets.bug': [
    Role.TESTEUR,
    Role.GAME_DESIGNER,
    Role.DEVELOPPEUR,
    ...MODERATION,
  ],
  /** Reprendre un dossier ou un ticket pris par un autre membre du staff. */
  'prises.forcer': RESPONSABLE_ET_PLUS,
  /** Casier : lecture (lot L8). */
  'sanctions.voir': [Role.ANIMATEUR, ...MODERATION],
  /** Casier : poser ou lever une sanction. */
  'sanctions.poser': MODERATEUR_ET_PLUS,
  /** Modération › Sécurité : connexions suspectes. */
  'securite.voir': DIRECTION,
  /** Modération › Journal (audit). */
  'audit.voir': RESPONSABLE_ET_PLUS,

  // Serveur
  /** Console : lire les lignes et l'état des serveurs de son grade. */
  'console.voir': CONSOLE,
  /** Console : envoyer les commandes de son grade (console.regles.ts tranche). */
  'console.executer': CONSOLE,
  /**
   * Créatures (docs/technique/CREATURES.md §5.1) : voir la page de tous les
   * serveurs, et mettre les apparitions en pause ou les relancer.
   */
  'creatures.voir': [
    Role.ANIMATEUR,
    Role.GAME_DESIGNER,
    Role.DEVELOPPEUR,
    ...MODERATEUR_ET_PLUS,
  ],
  /** Créatures : faire apparaître et retirer. */
  'creatures.poser': [Role.ANIMATEUR, ...MODERATEUR_ET_PLUS],
  /** Créatures : plafonds, mondes, apparitions par groupe de biomes. */
  'creatures.regler': [
    Role.GAME_DESIGNER,
    Role.DEVELOPPEUR,
    ...RESPONSABLE_ET_PLUS,
  ],
  /** Carte : le monde vu du ciel, les joueurs, la météo et les lumières posées. */
  'carte.voir': [
    Role.BUILDER,
    Role.ANIMATEUR,
    Role.GAME_DESIGNER,
    Role.DEVELOPPEUR,
    ...MODERATEUR_ET_PLUS,
  ],
  /** Carte : lancer ou arrêter un dessin, qui fait travailler le serveur de jeu. */
  'carte.dessiner': [Role.DEVELOPPEUR, ...RESPONSABLE_ET_PLUS],
  /** Météo : zones, mondes, tout le serveur. */
  'meteo.poser': [Role.ANIMATEUR, ...MODERATEUR_ET_PLUS],
  /** Lumières : poser, régler, éteindre, retirer. */
  'lumieres.poser': [Role.BUILDER, Role.ANIMATEUR, ...MODERATEUR_ET_PLUS],

  // Contenu
  /** Wiki et Idées : lire, écrire. */
  'wiki.editer': STAFF,
  'wiki.supprimer': [Role.SCENARISTE, ...MODERATEUR_ET_PLUS],
  /** Transferts : envoyer des fichiers à l'équipe, récupérer les siens. */
  'transferts.utiliser': STAFF,
  /**
   * Transferts : voir tous les envois et la place occupée, retirer celui d'un
   * autre. N'ouvre jamais un fichier qui ne lui est pas destiné.
   */
  'transferts.gerer': DIRECTION,
  /** Annonces Discord, tous les salons. */
  'discord.publier': [Role.COMMUNITY_MANAGER, ...RESPONSABLE_ET_PLUS],
  /** Annonces Discord, salon « build-updates » seulement (StaffMessagesService tranche). */
  'discord.build': [Role.BUILDER],

  // Réglages
  /** Réglages › Modèles : motifs de candidature et réponses types. */
  'reponses-types.gerer': MODERATEUR_ET_PLUS,
  /** Publier le manifeste du jeu et les versions du launcher (scripts de publication). */
  'publications.gerer': DIRECTION,
} as const satisfies Record<string, readonly Role[]>;

export type CapaciteFixe = keyof typeof TABLE;
/** `fichiers.<zone>` (zones de files.scopes.ts) et `fichiers.ecrire`. */
export type CapaciteFichiers = `fichiers.${string}`;
export type Capacite = CapaciteFixe | CapaciteFichiers;

/** Toutes les capacités fixes, dans l'ordre de la table. */
export const CAPACITES_FIXES = Object.keys(TABLE) as CapaciteFixe[];

/** Capacités d'un grade, triées : la table, puis les zones de fichiers. */
export function capacitesDe(role: Role): Capacite[] {
  const fixes = CAPACITES_FIXES.filter((c) =>
    (TABLE[c] as readonly Role[]).includes(role),
  );
  const zones: Capacite[] = zonesFichiersPour(role).map(
    (z): CapaciteFichiers => `fichiers.${z}`,
  );
  if (zones.length > 0 && ecritureFichiersPour(role)) {
    zones.push('fichiers.ecrire');
  }
  return [...fixes, ...zones];
}

/** Vrai si le grade a la capacité. */
export function aCapacite(role: Role, capacite: Capacite): boolean {
  if (capacite.startsWith('fichiers.')) {
    return capacitesDe(role).includes(capacite);
  }
  const grades = TABLE[capacite as CapaciteFixe] as readonly Role[] | undefined;
  return grades?.includes(role) ?? false;
}

/** Membre de l'équipe, quel que soit son grade (ni joueur ni whitelisté). */
export function estStaff(role: Role): boolean {
  return aCapacite(role, 'panel.acceder');
}

/** Vrai si le grade a au moins une capacité `fichiers.<zone>`. */
export function aAccesFichiers(role: Role): boolean {
  return zonesFichiersPour(role).length > 0;
}

/**
 * Le grade peut-il traiter un ticket de cette catégorie ? Toutes avec
 * `tickets.traiter`, « Bug » seulement avec `tickets.bug`.
 */
export function peutTraiterTicket(
  role: Role,
  categorie: TicketCategory,
): boolean {
  if (aCapacite(role, 'tickets.traiter')) return true;
  return categorie === TicketCategory.BUG && aCapacite(role, 'tickets.bug');
}

/** Grades qui ont au moins une des capacités, dans l'ordre des grades. */
export function gradesAyant(capacites: readonly Capacite[]): Role[] {
  return ORDRE_GRADES.filter((r) => capacites.some((c) => aCapacite(r, c)));
}

/**
 * Message de refus en français, pour le panel : « Réservé aux
 * administrateurs. » ou « Réservé à : Développeur, Administrateur,
 * Propriétaire. » Jamais de code de grade brut.
 */
export function messageRefus(capacites: readonly Capacite[]): string {
  const grades = gradesAyant(capacites);
  if (grades.length === 0) return 'Accès réservé.';
  if (
    grades.length === DIRECTION.length &&
    DIRECTION.every((r) => grades.includes(r))
  ) {
    return 'Réservé aux administrateurs.';
  }
  if (grades.length === 1 && grades[0] === Role.OWNER) {
    return 'Réservé au propriétaire.';
  }
  return `Réservé à : ${grades.map((r) => LIBELLES_GRADES[r]).join(', ')}.`;
}
