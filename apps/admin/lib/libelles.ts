/**
 * Dictionnaire central des libellés du panel (PANEL_V2 §2 principe 9, §5.4) :
 * grades, catégories et statuts de ticket, actions du journal, sources,
 * serveurs. Un seul endroit : aucune page ne recopie un libellé ni n'affiche
 * un code brut. Les tons d'affichage des statuts sont dans lib/statuts.ts.
 */

import type { FamilleGrade, Role, TicketCategory, TicketStatus } from './types';

// ──────────────────────────── Grades ────────────────────────────

/**
 * Ordre des grades, du joueur au propriétaire. Sert à l'affichage (listes,
 * fenêtre « Changer de grade ») ; l'API reste seule juge des droits.
 */
export const ORDRE_GRADES: readonly Role[] = [
  'PLAYER',
  'WHITELISTED',
  'TESTEUR',
  'BUILDER',
  'GRAPHISTE',
  'SCENARISTE',
  'COMMUNITY_MANAGER',
  'ANIMATEUR',
  'GAME_DESIGNER',
  'HELPER',
  'MODELISATEUR',
  'DEVELOPPEUR',
  'WHITELIST_REVIEWER',
  'MODERATOR',
  'RESPONSABLE',
  'ADMIN',
  'OWNER',
];

/** Libellés des grades (mêmes mots que l'API, auth/capacites.ts). */
export const LIBELLES_GRADES: Record<Role, string> = {
  PLAYER: 'Joueur',
  WHITELISTED: 'Whitelisté',
  TESTEUR: 'Testeur',
  BUILDER: 'Builder',
  GRAPHISTE: 'Graphiste',
  SCENARISTE: 'Scénariste',
  COMMUNITY_MANAGER: 'Community manager',
  ANIMATEUR: 'Animateur',
  GAME_DESIGNER: 'Game designer',
  HELPER: 'Helper',
  MODELISATEUR: 'Modélisateur',
  DEVELOPPEUR: 'Développeur',
  WHITELIST_REVIEWER: 'Recruteur',
  MODERATOR: 'Modérateur',
  RESPONSABLE: 'Responsable',
  ADMIN: 'Administrateur',
  OWNER: 'Propriétaire',
};

/** Famille de chaque grade de l'équipe (même table que l'API, auth/grades.ts). */
export const FAMILLE_GRADE: Partial<Record<Role, FamilleGrade>> = {
  TESTEUR: 'essai',
  BUILDER: 'creation',
  GRAPHISTE: 'creation',
  SCENARISTE: 'animation',
  COMMUNITY_MANAGER: 'animation',
  ANIMATEUR: 'animation',
  GAME_DESIGNER: 'technique',
  HELPER: 'moderation',
  MODELISATEUR: 'creation',
  DEVELOPPEUR: 'technique',
  WHITELIST_REVIEWER: 'moderation',
  MODERATOR: 'moderation',
  RESPONSABLE: 'direction',
  ADMIN: 'direction',
  OWNER: 'direction',
};

/** Familles dans l'ordre d'affichage de la page Équipe. */
export const FAMILLES_GRADES: ReadonlyArray<{ code: FamilleGrade; label: string }> = [
  { code: 'direction', label: 'Direction' },
  { code: 'moderation', label: 'Modération' },
  { code: 'animation', label: 'Animation' },
  { code: 'creation', label: 'Création' },
  { code: 'technique', label: 'Technique' },
  { code: 'essai', label: 'Essai' },
];

/** Famille d'un grade ; null pour un joueur ou un grade inconnu. */
export function familleGrade(role: string | null | undefined): FamilleGrade | null {
  return role ? (FAMILLE_GRADE[role as Role] ?? null) : null;
}

export function libelleGrade(role: string | null | undefined): string {
  if (!role) return '—';
  return LIBELLES_GRADES[role as Role] ?? 'Grade inconnu';
}

/** Rang d'un grade dans ORDRE_GRADES (−1 si inconnu). */
export function rangGrade(role: string | null | undefined): number {
  return role ? ORDRE_GRADES.indexOf(role as Role) : -1;
}

/** Membre de l'équipe : tout grade qui a une famille (ni joueur ni whitelisté). */
export function estStaff(role: string | null | undefined): boolean {
  return familleGrade(role) !== null;
}

// ──────────────────────────── Tickets ────────────────────────────

export const LIBELLE_CATEGORIE_TICKET: Record<TicketCategory, string> = {
  BUG: 'Bug',
  REPORT_PLAYER: 'Signalement',
  WHITELIST_APPEAL: 'Contestation',
  PURCHASE_ISSUE: 'Achat',
  OTHER: 'Autre',
};

/** Forme longue (filtre, panneau latéral). */
export const LIBELLE_CATEGORIE_TICKET_LONG: Record<TicketCategory, string> = {
  BUG: 'Bug',
  REPORT_PLAYER: 'Signalement d’un joueur',
  WHITELIST_APPEAL: 'Contestation de whitelist',
  PURCHASE_ISSUE: 'Achat',
  OTHER: 'Autre',
};

export const CATEGORIES_TICKET: readonly TicketCategory[] = [
  'BUG',
  'REPORT_PLAYER',
  'WHITELIST_APPEAL',
  'PURCHASE_ISSUE',
  'OTHER',
];

export function libelleCategorie(c: string): string {
  return LIBELLE_CATEGORIE_TICKET[c as TicketCategory] ?? 'Autre';
}

export const LIBELLE_STATUT_TICKET: Record<TicketStatus, string> = {
  OPEN: 'Ouvert',
  IN_PROGRESS: 'En cours',
  RESOLVED: 'Résolu',
  CLOSED: 'Fermé',
};

// ──────────────────────────── Journal (audit) ────────────────────────────

export const LIBELLE_SOURCE: Record<string, string> = {
  panel: 'Panel',
  discord: 'Discord',
  launcher: 'Launcher',
  system: 'Système',
  game: 'Jeu',
};

export function libelleSource(s: string): string {
  return LIBELLE_SOURCE[s] ?? 'Autre';
}

/** Familles d'actions, pour le filtre du journal (préfixe du code). */
export const FAMILLES_AUDIT: ReadonlyArray<{ prefixe: string; label: string }> = [
  { prefixe: 'whitelist', label: 'Candidatures' },
  { prefixe: 'douane', label: 'Douane' },
  { prefixe: 'ticket', label: 'Tickets' },
  { prefixe: 'role', label: 'Grades' },
  { prefixe: 'player', label: 'Joueurs' },
  { prefixe: 'files', label: 'Fichiers' },
  { prefixe: 'transfert', label: 'Transferts' },
  { prefixe: 'avancees', label: 'Avancées' },
  { prefixe: 'abilities', label: 'Techniques' },
  { prefixe: 'console', label: 'Console' },
  { prefixe: 'creatures', label: 'Créatures' },
  { prefixe: 'carte', label: 'Carte' },
  { prefixe: 'meteo', label: 'Météo' },
  { prefixe: 'lumieres', label: 'Lumières' },
  { prefixe: 'discord', label: 'Annonces Discord' },
  { prefixe: 'release', label: 'Versions du launcher' },
  { prefixe: 'manifest', label: 'Manifeste du jeu' },
];

const PARTIE: Record<string, string> = { hrp: 'HRP', rp: 'RP' };
const DECISION: Record<string, string> = {
  approved: 'validé',
  needs_revision: 'à revoir',
  rejected: 'refusé',
};

/** Actions connues (codes en minuscules). */
const ACTIONS: Record<string, string> = {
  'whitelist.approve': 'Candidature acceptée',
  'whitelist.reject': 'Candidature refusée',
  'whitelist.revise': 'Candidature à revoir',
  'whitelist.approved': 'Écrit validé (HRP et RP)',
  'whitelist.needs_revision': 'Écrit à revoir (HRP et RP)',
  'whitelist.rejected': 'Écrit refusé (HRP et RP)',
  'whitelist.claim': 'Candidature prise',
  'whitelist.release': 'Candidature relâchée',
  'whitelist.release.force': 'Candidature reprise de force',
  'whitelist.reset': 'Candidature remise à zéro',
  'whitelist.note_privee': 'Note privée de l’écrit modifiée',
  'whitelist.voix.ecoute': 'Voix écoutée',
  'whitelist.oral.approved': 'Oral accepté',
  'whitelist.oral.needs_revision': 'Oral à revoir',
  'whitelist.oral.rejected': 'Oral refusé',
  'whitelist.oral.repasser': 'Oral à repasser exigé',
  'ticket.claim': 'Ticket pris',
  'ticket.release': 'Ticket relâché',
  'ticket.release.force': 'Ticket repris de force',
  'ticket.open': 'Ticket rouvert',
  'ticket.in_progress': 'Ticket passé en cours',
  'ticket.resolved': 'Ticket résolu',
  'ticket.closed': 'Ticket fermé',
  'role.change': 'Grade changé',
  'player.ip.view': 'Adresse IP affichée',
  'player.2fa.enable': 'Double authentification activée',
  'player.2fa.disable': 'Double authentification désactivée',
  'player.discord.link': 'Discord lié',
  'player.discord.unlink': 'Discord délié',
  'anomaly.ip.view': 'Adresse IP d’une connexion suspecte affichée',
  'douane.seance.create': 'Séance de douane planifiée',
  'douane.seance.update': 'Séance de douane modifiée',
  'douane.seance.cloture': 'Séance de douane close',
  'douane.seance.cancel': 'Séance de douane annulée',
  'douane.reservation.missed': 'Séance manquée',
  'douane.reservation.cancel': 'Candidat retiré d’une séance',
  'douane.presence.arrivee': 'Arrivée au hall',
  'douane.presence.appel': 'Appel au bureau',
  'douane.presence.depart': 'Sortie de la douane',
  'douane.presence.retrait': 'Retrait du hall',
  'douane.presence.report': 'Passage reporté',
  'douane.dossier.read': 'Dossier lu au Poste de garde',
  'douane.jeu.decision': 'Oral décidé en jeu',
  'files.read': 'Fichier lu',
  'files.write': 'Fichier enregistré',
  'files.upload': 'Fichier envoyé',
  'files.delete': 'Fichier supprimé',
  'files.mkdir': 'Dossier créé',
  'files.move': 'Fichier déplacé',
  'files.reload': 'Plugin rechargé',
  'files.nexo.animated-item': 'Item animé Nexo créé',
  'transfert.envoi': 'Fichiers transférés',
  'transfert.retrait': 'Envoi de quelqu’un d’autre retiré',
  'transfert.effacement': 'Fichiers d’un envoi effacés',
  'transfert.jar.refus': 'Envoi d’un .jar refusé',
  'avancees.retrait': 'Réalisation de quelqu’un d’autre retirée',
  'abilities.deploy': 'Techniques déployées',
  'discord.message.create': 'Annonce créée',
  'discord.message.edit': 'Annonce modifiée',
  'discord.message.update': 'Annonce enregistrée',
  'discord.message.preview': 'Annonce envoyée en aperçu',
  'discord.message.publish': 'Annonce publiée',
  'discord.message.remove': 'Annonce retirée',
  'discord.message.delete': 'Annonce supprimée',
  'release.publish': 'Version du launcher publiée',
  'release.delete': 'Version du launcher supprimée',
  'manifest.publish': 'Manifeste du jeu publié',
  'console.commande': 'Commande envoyée à un serveur',
  'console.issue': 'Issue d’une commande de la console',
  'console.refus': 'Commande de la console refusée',
  'creatures.apparaitre': 'Créatures posées',
  'creatures.retirer': 'Créatures retirées',
  'creatures.pause': 'Apparitions en pause ou relancées',
  'creatures.plafonds': 'Plafonds de créatures changés',
  'creatures.mondes': 'Mondes des créatures changés',
  'creatures.regles': 'Apparitions de créatures changées',
  'creatures.issue': 'Issue d’un ordre sur les créatures',
  'carte.dessiner': 'Dessin de la carte lancé',
  'carte.arreter': 'Dessin de la carte arrêté',
  'carte.issue': 'Issue d’un ordre sur la carte',
  'meteo.poser': 'Zone de météo posée',
  'meteo.modifier': 'Zone de météo modifiée',
  'meteo.retirer': 'Zone de météo retirée',
  'meteo.globale': 'Météo du serveur changée',
  'meteo.monde': 'Météo d’un monde changée',
  'meteo.issue': 'Issue d’un ordre sur la météo',
  'lumieres.poser': 'Lumière posée',
  'lumieres.modifier': 'Lumière modifiée',
  'lumieres.allumer': 'Lumières allumées ou éteintes',
  'lumieres.retirer': 'Lumières retirées',
  'lumieres.verifier': 'Lumières vérifiées',
  'lumieres.issue': 'Issue d’un ordre sur les lumières',
};

/**
 * Libellé français d'une action du journal. Les décisions par partie
 * (`whitelist.hrp.approved`) sont composées ; une action inconnue prend le nom
 * de sa famille, jamais le code brut.
 */
export function libelleAction(code: string): string {
  const c = code.toLowerCase();
  const connu = ACTIONS[c];
  if (connu) return connu;
  const partie = /^whitelist\.(hrp|rp)\.(approved|needs_revision|rejected)$/.exec(c);
  if (partie) return `Écrit ${PARTIE[partie[1]!]} ${DECISION[partie[2]!]}`;
  const famille = FAMILLES_AUDIT.find((f) => c.startsWith(`${f.prefixe}.`));
  return famille ? `${famille.label} · autre action` : 'Autre action';
}

/** Ce que vise une action, par genre (« manifest:<id> »). Sans lien ni nom propre. */
const CIBLES: Record<string, string> = {
  anomaly: 'Connexion suspecte',
  'douane-reservation': 'Place en séance de douane',
  'staff-discord-message': 'Annonce',
  release: 'Version du launcher',
  manifest: 'Manifeste du jeu',
  abilities: 'Techniques',
  transfert: 'Envoi de fichiers',
  realisation: 'Réalisation',
};

/** Plugins rechargés depuis Fichiers (mêmes mots que l'API, files.scopes.ts). MagicSpells : ancien journal. */
const RECHARGES: Record<string, string> = {
  nexo: 'Nexo',
  creator: 'Création de personnage',
  magicspells: 'MagicSpells',
  mythicmobs: 'MythicMobs',
  modelengine: 'ModelEngine',
  emotes: 'Emotes',
  abilities: 'Techniques',
};

/** Nom français de ce que vise une action ; null pour un compte, dont le nom est déjà affiché. */
export function libelleCible(genre: string, id: string): string | null {
  if (genre === 'user') return null;
  if (genre === 'console') return `Console ${libelleServeur(id)}`;
  if (genre === 'creatures') return `Créatures ${libelleServeur(id)}`;
  if (genre === 'carte') return `Carte ${libelleServeur(id)}`;
  if (genre === 'meteo') return `Météo ${libelleServeur(id)}`;
  if (genre === 'lumieres') return `Lumières ${libelleServeur(id)}`;
  if (genre === 'reload') return RECHARGES[id] ?? 'Plugin';
  return CIBLES[genre] ?? 'Autre élément';
}

// ──────────────────────────── Serveurs ────────────────────────────

/**
 * Serveurs connus (identifiant renvoyé par l'API → nom affiché). Aucune
 * adresse ici. Le sélecteur de serveur reste caché tant qu'il n'y en a qu'un.
 */
const SERVEURS: Record<string, string> = {
  dev: 'Développement',
  prod: 'Production',
  build: 'Build',
};

export function libelleServeur(id: string | null | undefined): string {
  if (!id) return '—';
  return SERVEURS[id] ?? id;
}

// ──────────────────────────── Personnages (jeu) ────────────────────────────

/** Grades RP de ShinobiCore (character/Rank.java), mêmes libellés que le launcher. */
const GRADES_RP: Record<string, string> = {
  ACADEMICIEN: 'Académicien',
  GENIN: 'Genin',
  GENIN_CONFIRME: 'Genin confirmé',
  CHUNIN: 'Chūnin',
  KONIN: 'Konin',
  TOKUBETSU_JONIN: 'Tokubetsu Jōnin',
  JONIN: 'Jōnin',
  COMMANDANT_JONIN: 'Commandant Jōnin',
  KAGE: 'Kage',
};

/** « GENIN_CONFIRME » → « Genin confirmé » ; code inconnu mis en forme. */
export function libelleGradeRp(code: string | null | undefined): string {
  if (!code) return '—';
  const connu = GRADES_RP[code.toUpperCase()];
  if (connu) return connu;
  const mots = code.toLowerCase().replace(/_/g, ' ').trim();
  return mots ? mots.charAt(0).toUpperCase() + mots.slice(1) : '—';
}
