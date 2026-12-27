/**
 * Navigation du panel v3 (PANEL_V3 §2) : chaque page est une ligne de la
 * barre de gauche, rangée sous un titre simple. Aucune adresse ne change (le
 * bot renvoie vers /tickets/<id>, le jeu vers /whitelist/<id>). Chaque page
 * déclare les capacités qui l'ouvrent ; un groupe sans page permise
 * n'apparaît pas.
 */

import type { NomIcone } from '@/components/ui/Icone';
import { UNE_ZONE_FICHIERS, aUneCapacite, type ExigenceCapacite } from './droits';

export type ClePage =
  | 'accueil'
  | 'joueurs'
  | 'candidatures'
  | 'douane'
  | 'creneaux'
  | 'tickets'
  | 'securite'
  | 'journal'
  | 'console'
  | 'carte'
  | 'creatures'
  | 'fichiers'
  | 'wiki'
  | 'idees'
  | 'annonces'
  | 'transferts'
  | 'avancees'
  | 'equipe'
  | 'statistiques';

export interface PageNav {
  cle: ClePage;
  label: string;
  /** Ce que l'on fait sur la page, en une phrase (accueil, palette). */
  phrase: string;
  href: string;
  icone: NomIcone;
  /** Au moins une de ces capacités ouvre la page (liste vide : tout le staff). */
  capacites: readonly ExigenceCapacite[];
  /** Lettre du raccourci « G puis … ». */
  touche: string;
}

export interface GroupeNav {
  cle: string;
  /** null : la page est seule, sans titre (Accueil). */
  label: string | null;
  pages: readonly PageNav[];
}

export const GROUPES: readonly GroupeNav[] = [
  {
    cle: 'accueil',
    label: null,
    pages: [
      {
        cle: 'accueil',
        label: 'Accueil',
        phrase: 'Voir ce qui t’attend.',
        href: '/dashboard',
        icone: 'house',
        capacites: [],
        touche: 'a',
      },
    ],
  },
  {
    cle: 'joueurs',
    label: 'Joueurs',
    pages: [
      {
        cle: 'joueurs',
        label: 'Joueurs',
        phrase: 'Retrouver un joueur, sa fiche et son casier.',
        href: '/players',
        icone: 'users',
        capacites: ['joueurs.voir'],
        touche: 'j',
      },
      {
        cle: 'candidatures',
        label: 'Candidatures',
        phrase: 'Relire les écrits et décider.',
        href: '/whitelist',
        icone: 'scroll-text',
        capacites: ['candidatures.relire'],
        touche: 'c',
      },
      {
        cle: 'douane',
        label: 'Douane',
        phrase: 'Planifier et suivre les séances d’examen.',
        href: '/douane',
        icone: 'landmark',
        capacites: ['douane.organiser'],
        touche: 'd',
      },
      {
        // Ancien système (un candidat par créneau), servi jusqu'à la mise en
        // service de la douane en jeu.
        cle: 'creneaux',
        label: 'Anciens créneaux',
        phrase: 'Suivre les oraux pris avec l’ancien système.',
        href: '/oral-slots',
        icone: 'clock',
        capacites: ['douane.organiser'],
        touche: 'h',
      },
    ],
  },
  {
    cle: 'moderation',
    label: 'Modération',
    pages: [
      {
        cle: 'tickets',
        label: 'Tickets',
        phrase: 'Répondre aux joueurs.',
        href: '/tickets',
        icone: 'ticket',
        capacites: ['tickets.traiter', 'tickets.bug'],
        touche: 'm',
      },
      {
        cle: 'securite',
        label: 'Sécurité',
        phrase: 'Vérifier les connexions suspectes.',
        href: '/anomalies',
        icone: 'shield',
        capacites: ['securite.voir'],
        touche: 's',
      },
      {
        cle: 'journal',
        label: 'Journal',
        phrase: 'Retrouver qui a fait quoi.',
        href: '/audit',
        icone: 'history',
        capacites: ['audit.voir'],
        touche: 'l',
      },
    ],
  },
  {
    cle: 'serveur',
    label: 'Serveur',
    pages: [
      {
        cle: 'console',
        label: 'Console',
        phrase: 'Suivre un serveur, lancer une commande.',
        href: '/console',
        icone: 'square-terminal',
        capacites: ['console.voir'],
        touche: 'k',
      },
      {
        cle: 'carte',
        label: 'Carte',
        phrase: 'Poser une créature, une météo ou une lumière.',
        href: '/carte',
        icone: 'map',
        capacites: ['carte.voir'],
        touche: 'o',
      },
      {
        cle: 'creatures',
        label: 'Créatures',
        phrase: 'Voir la faune, faire apparaître, mettre en pause.',
        href: '/creatures',
        icone: 'paw-print',
        capacites: ['creatures.voir'],
        touche: 'r',
      },
      {
        cle: 'fichiers',
        label: 'Fichiers',
        phrase: 'Ouvrir les fichiers du serveur.',
        href: '/files',
        icone: 'folder',
        capacites: [UNE_ZONE_FICHIERS],
        touche: 'f',
      },
    ],
  },
  {
    cle: 'contenu',
    label: 'Contenu',
    pages: [
      {
        cle: 'wiki',
        label: 'Wiki',
        phrase: 'Lire et compléter la documentation du staff.',
        href: '/wiki',
        icone: 'book-open',
        capacites: ['wiki.editer'],
        touche: 'w',
      },
      {
        cle: 'idees',
        label: 'Idées',
        phrase: 'Proposer une idée, suivre son avancement.',
        href: '/wiki/ideas',
        icone: 'lightbulb',
        capacites: ['wiki.editer'],
        touche: 'i',
      },
      {
        cle: 'annonces',
        label: 'Annonces Discord',
        phrase: 'Rédiger et publier un message.',
        href: '/discord',
        icone: 'megaphone',
        // Builder : le salon build-updates seulement (discord.build).
        capacites: ['discord.publier', 'discord.build'],
        touche: 'n',
      },
      {
        cle: 'transferts',
        label: 'Transferts',
        phrase: 'Envoyer un fichier à quelqu’un de l’équipe.',
        href: '/transferts',
        icone: 'arrow-left-right',
        capacites: ['transferts.utiliser'],
        touche: 't',
      },
    ],
  },
  {
    cle: 'equipe',
    label: 'Équipe',
    pages: [
      {
        cle: 'avancees',
        label: 'Avancées',
        phrase: 'Voir sur quoi chacun travaille.',
        href: '/avancees',
        icone: 'hammer',
        capacites: [],
        touche: 'v',
      },
      {
        cle: 'equipe',
        label: 'Équipe et grades',
        phrase: 'Voir les membres et l’accès des grades.',
        href: '/equipe',
        icone: 'user-cog',
        capacites: ['equipe.voir'],
        touche: 'e',
      },
      {
        cle: 'statistiques',
        label: 'Statistiques',
        phrase: 'Voir l’activité du serveur en chiffres.',
        href: '/pilotage',
        icone: 'chart-line',
        capacites: ['pilotage.voir'],
        touche: 'p',
      },
    ],
  },
];

export interface OngletNav {
  cle: string;
  label: string;
  href: string;
  capacites: readonly ExigenceCapacite[];
}

/** Réglages : pied de barre et menu du compte, ouverts à tout le staff (onglets filtrés). */
export const ONGLETS_REGLAGES: readonly OngletNav[] = [
  { cle: 'compte', label: 'Compte', href: '/settings', capacites: [] },
  {
    cle: 'preferences',
    label: 'Préférences',
    href: '/settings?onglet=preferences',
    capacites: [],
  },
  {
    cle: 'modeles',
    label: 'Modèles',
    href: '/settings?onglet=modeles',
    capacites: ['reponses-types.gerer'],
  },
];

export function ongletsPermis(
  onglets: readonly OngletNav[],
  capacites: readonly string[],
): OngletNav[] {
  return onglets.filter((o) => aUneCapacite(capacites, o.capacites));
}

/** Groupes visibles pour ce compte, avec leurs seules pages permises. */
export function groupesPermis(capacites: readonly string[]): GroupeNav[] {
  return GROUPES.map((g) => ({
    ...g,
    pages: g.pages.filter((p) => aUneCapacite(capacites, p.capacites)),
  })).filter((g) => g.pages.length > 0);
}

/** Pages visibles pour ce compte, dans l'ordre de la barre. */
export function pagesPermises(capacites: readonly string[]): PageNav[] {
  return groupesPermis(capacites).flatMap((g) => g.pages);
}

/** La page de la barre qui couvre l'adresse : la plus précise gagne (/wiki/ideas avant /wiki). */
export function pageCourante(chemin: string): { groupe: GroupeNav; page: PageNav } | null {
  let meilleur: { groupe: GroupeNav; page: PageNav } | null = null;
  for (const groupe of GROUPES) {
    for (const page of groupe.pages) {
      const couvre = chemin === page.href || chemin.startsWith(`${page.href}/`);
      if (couvre && page.href.length > (meilleur?.page.href.length ?? 0)) meilleur = { groupe, page };
    }
  }
  return meilleur;
}
