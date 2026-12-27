import { Role } from '@prisma/client';
import { RELOAD_TARGETS } from '../files/files.scopes';
import {
  capacitesDe,
  estStaff,
  LIBELLES_GRADES,
  ORDRE_GRADES,
  type Capacite,
  type CapaciteFixe,
} from './capacites';

/**
 * Présentation des grades de l'équipe pour la page « Équipe et grades » du
 * panel (PANEL_V3 §5) : famille, phrases, libellés des capacités. Aucun droit
 * ici : les accès viennent de capacites.ts, ce fichier les met en mots.
 */

export type FamilleGrade =
  | 'direction'
  | 'moderation'
  | 'animation'
  | 'creation'
  | 'technique'
  | 'essai';

/** Libellé français de chaque capacité fixe : le seul endroit, panel compris. */
export const LIBELLES_CAPACITES: Record<CapaciteFixe, string> = {
  'panel.acceder': 'Se connecter au panel',
  'pilotage.voir': 'Voir les statistiques de base',
  'pilotage.analyses': 'Voir les statistiques détaillées',
  'pilotage.demographie': 'Voir la démographie des joueurs',
  'pilotage.revenus': 'Voir les revenus',
  'equipe.voir': 'Voir l’équipe et les accès de chaque grade',
  'grades.changer': 'Changer le grade d’un compte',
  'joueurs.voir': 'Voir la liste et les fiches des joueurs',
  'joueurs.ip': 'Afficher l’adresse IP d’un joueur',
  'candidatures.relire': 'Relire et trancher les candidatures',
  'candidatures.reinitialiser': 'Remettre une candidature à zéro',
  'douane.organiser': 'Organiser les séances de douane',
  'douane.examiner': 'Examiner un candidat à la douane',
  'tickets.traiter': 'Traiter tous les tickets',
  'tickets.bug': 'Traiter les tickets « Bug »',
  'prises.forcer': 'Reprendre un dossier pris par un autre',
  'sanctions.voir': 'Lire le casier d’un joueur',
  'sanctions.poser': 'Poser et lever une sanction',
  'securite.voir': 'Voir les connexions suspectes',
  'audit.voir': 'Lire le journal',
  'console.voir': 'Lire la console du serveur',
  'console.executer': 'Envoyer des commandes à la console',
  'creatures.voir': 'Voir les créatures et les mettre en pause',
  'creatures.poser': 'Faire apparaître et retirer des créatures',
  'creatures.regler': 'Régler les apparitions des créatures',
  'carte.voir': 'Voir la carte, les joueurs et ce qui y est posé',
  'carte.dessiner': 'Faire dessiner la carte par le serveur',
  'meteo.poser': 'Régler la météo du serveur, d’un monde ou d’une zone',
  'lumieres.poser': 'Poser, éteindre et retirer des lumières',
  'wiki.editer': 'Lire et écrire dans le wiki et les idées',
  'wiki.supprimer': 'Supprimer un article du wiki',
  'transferts.utiliser': 'Échanger des fichiers avec l’équipe',
  'transferts.gerer': 'Voir et retirer tous les transferts de fichiers',
  'discord.publier': 'Publier des annonces Discord dans tous les salons',
  'discord.build': 'Publier des annonces dans build-updates',
  'reponses-types.gerer': 'Gérer les modèles de réponses',
  'publications.gerer': 'Publier les versions du jeu et du launcher',
};

/** Libellé d'une capacité, zones de fichiers comprises (`fichiers.nexo`…). */
export function libelleCapacite(c: Capacite): string {
  if (!c.startsWith('fichiers.')) return LIBELLES_CAPACITES[c as CapaciteFixe];
  const zone = c.slice('fichiers.'.length);
  if (zone === 'ecrire') return 'Modifier les fichiers de ses dossiers';
  if (zone === 'plugins') return 'Voir les fichiers de tous les plugins';
  if (zone === 'racine') return 'Voir tous les fichiers du serveur';
  return `Voir les fichiers : ${RELOAD_TARGETS[zone]?.label ?? zone}`;
}

/** Grades de l'équipe : tous sauf Joueur et Whitelisté. */
export type GradeStaff = Exclude<Role, 'PLAYER' | 'WHITELISTED'>;

/** Famille et phrases de chaque grade de l'équipe (PANEL_V3 §5 et §6.3). */
const PRESENTATION: Record<
  GradeStaff,
  { famille: FamilleGrade; description: readonly string[] }
> = {
  [Role.TESTEUR]: {
    famille: 'essai',
    description: [
      'Traite les tickets « Bug ».',
      'Écrit dans le wiki et les idées.',
      'Voit les statistiques de base.',
    ],
  },
  [Role.BUILDER]: {
    famille: 'creation',
    description: [
      'Ouvre la console du serveur build et y envoie les commandes de construction.',
      'Voit la carte et y pose des lumières.',
      'Publie des annonces dans build-updates, sans mention générale.',
      'Lit les textures, objets, glyphes et recettes Nexo, sans pouvoir les modifier.',
      'Écrit dans le wiki et les idées, voit les statistiques de base.',
    ],
  },
  [Role.GRAPHISTE]: {
    famille: 'creation',
    description: [
      'Modifie les textures et modèles Nexo et les ressources du créateur de personnage.',
      'Lit les objets et les glyphes Nexo, sans pouvoir les modifier.',
      'Écrit dans le wiki et les idées.',
      'Voit les statistiques de base.',
    ],
  },
  [Role.SCENARISTE]: {
    famille: 'animation',
    description: [
      'Écrit dans le wiki et les idées, et peut supprimer un article.',
      'Voit les statistiques de base.',
    ],
  },
  [Role.COMMUNITY_MANAGER]: {
    famille: 'animation',
    description: [
      'Publie des annonces Discord dans tous les salons.',
      'Voit les statistiques détaillées.',
      'Écrit dans le wiki et les idées.',
    ],
  },
  [Role.ANIMATEUR]: {
    famille: 'animation',
    description: [
      'Consulte les fiches des joueurs, sans leur IP, leurs tickets ni leur candidature.',
      'Lit le casier.',
      'Voit la carte et y pose créatures, météo et lumières.',
      'Écrit dans le wiki et les idées, voit les statistiques de base.',
    ],
  },
  [Role.GAME_DESIGNER]: {
    famille: 'technique',
    description: [
      'Traite les tickets « Bug ».',
      'Voit les statistiques détaillées.',
      'Voit la carte et règle les apparitions des créatures.',
      'Écrit dans le wiki et les idées.',
    ],
  },
  [Role.HELPER]: {
    famille: 'moderation',
    description: [
      'Traite tous les tickets.',
      'Consulte les fiches des joueurs, sans leur IP, et lit le casier.',
      'Écrit dans le wiki et les idées, voit les statistiques de base.',
    ],
  },
  [Role.MODELISATEUR]: {
    famille: 'creation',
    description: [
      'Modifie les fichiers Nexo, sauf ses réglages, les emotes et les ressources du créateur de personnage.',
      'Écrit dans le wiki et les idées.',
      'Voit les statistiques de base.',
    ],
  },
  [Role.DEVELOPPEUR]: {
    famille: 'technique',
    description: [
      'Modifie les fichiers des plugins de jeu.',
      'Ouvre la console du serveur dev et y envoie les commandes de son métier.',
      'Voit la carte et la fait dessiner, règle les apparitions des créatures.',
      'Traite les tickets « Bug ».',
      'Écrit dans le wiki et les idées, voit les statistiques de base.',
    ],
  },
  [Role.WHITELIST_REVIEWER]: {
    famille: 'moderation',
    description: [
      'Relit et tranche les candidatures.',
      'Organise les séances de douane et y examine les candidats.',
      'Traite tous les tickets.',
      'Consulte les fiches des joueurs, sans leur IP, et lit le casier.',
      'Écrit dans le wiki et les idées, voit les statistiques de base.',
    ],
  },
  [Role.MODERATOR]: {
    famille: 'moderation',
    description: [
      'Fait tout ce que fait un recruteur.',
      'Pose et lève les sanctions.',
      'Ouvre la console des serveurs dev et prod et y envoie les commandes de modération.',
      'Voit la carte et y pose créatures, météo et lumières.',
      'Voit l’équipe, les accès de chaque grade et les statistiques détaillées.',
      'Gère les modèles de réponses et supprime des articles du wiki.',
    ],
  },
  [Role.RESPONSABLE]: {
    famille: 'direction',
    description: [
      'Fait tout ce que fait un modérateur.',
      'Reprend un dossier pris par un autre membre de l’équipe.',
      'Publie des annonces Discord dans tous les salons.',
      'Règle les apparitions des créatures et fait dessiner la carte.',
      'Lit le journal, sans les adresses IP.',
    ],
  },
  [Role.ADMIN]: {
    famille: 'direction',
    description: [
      'Fait tout ce que fait un responsable.',
      'Change les grades en dessous du sien.',
      'Voit les connexions suspectes et les adresses IP.',
      'Remet une candidature à zéro.',
      'Modifie les fichiers de tous les plugins.',
      'Ouvre la console de tous les serveurs, sauf les commandes réservées au propriétaire.',
      'Publie les versions du jeu et du launcher.',
    ],
  },
  [Role.OWNER]: {
    famille: 'direction',
    description: [
      'Fait tout ce que fait un administrateur.',
      'Envoie toutes les commandes à la console de tous les serveurs.',
      'Modifie tous les fichiers du serveur.',
      'Voit les revenus.',
    ],
  },
};

/** Un grade tel que GET /admin/grades le décrit. */
export interface GradeEquipe {
  code: Role;
  nom: string;
  famille: FamilleGrade;
  description: string[];
  capacites: Array<{ code: Capacite; libelle: string }>;
  /** Comptes actifs (non bannis) à ce grade. */
  membres: number;
}

/** Grades de l'équipe, du plus haut au plus bas. */
export const GRADES_STAFF = ORDRE_GRADES.filter((r): r is GradeStaff =>
  estStaff(r),
).reverse();

/** Fiche d'un grade de l'équipe. `membres` est compté par l'appelant. */
export function presenterGrade(code: GradeStaff, membres: number): GradeEquipe {
  const { famille, description } = PRESENTATION[code];
  return {
    code,
    nom: LIBELLES_GRADES[code],
    famille,
    description: [...description],
    capacites: capacitesDe(code).map((c) => ({
      code: c,
      libelle: libelleCapacite(c),
    })),
    membres,
  };
}
