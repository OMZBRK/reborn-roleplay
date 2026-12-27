import type { EtatCommande, RaisonDoubleAuth } from '@/components/console/types';
import type { TonBadge } from '@/lib/statuts';

/**
 * Ce que les pages du pont ont en commun (docs/technique/CREATURES.md §4 et §5) :
 * créatures, carte, météo, lumières. Dates en millisecondes Unix.
 */

/** Ce que l'on sait du plugin sur ce serveur (§5.2). */
export type Installation = 'oui' | 'absent' | 'console_ancienne' | 'inconnu';

export interface Presence {
  enLigne: boolean;
  /** null : jamais vu depuis le démarrage de l'API. */
  derniereNouvelle: number | null;
  installation: Installation;
  versionPlugin: string | null;
}

export interface ServeurPont extends Presence {
  id: string;
}

export interface ListeServeurs {
  /** Ce qui empêche cette session d'agir, null sinon. */
  raison: RaisonDoubleAuth | null;
  serveurs: ServeurPont[];
}

export interface OrdreEnvoye {
  id: string;
  action: string;
  resume: string;
  acteur: string;
  t: number;
  etat: EtatCommande;
  detail: string | null;
}

/** Réponse de /v1/admin/<module>/:serveur, relue chaque seconde. */
export interface ReponsePont extends Presence {
  /** Retard du jeu au dernier échange, en millisecondes (§5.2). */
  retardMs: number;
  /** Heure où le serveur a relevé l'état. */
  etatA: number | null;
  empreinte: string | null;
  ordres: OrdreEnvoye[];
}

/** La même, pour un module qui a un état léger et un détail renvoyé seulement quand il change. */
export interface ReponseDetail<Etat, Detail> extends ReponsePont {
  etat: Etat | null;
  detail: Detail | null;
}

/** Issue d'un ordre : mêmes codes que la console, au masculin. */
export const ISSUES_ORDRE: Record<EtatCommande, { label: string; ton: TonBadge }> = {
  attente: { label: 'Envoi', ton: 'vide' },
  remise: { label: 'Reçu par le serveur', ton: 'info' },
  faite: { label: 'Fait', ton: 'succes' },
  refusee: { label: 'Refusé', ton: 'danger' },
  inconnue: { label: 'Pas prévu sur ce serveur', ton: 'attention' },
  mal_ecrite: { label: 'Mal rempli', ton: 'attention' },
  erreur: { label: 'Erreur du serveur', ton: 'danger' },
  expiree: { label: 'Pas parti à temps', ton: 'attention' },
  sans_reponse: { label: 'Sans réponse', ton: 'neutre' },
};
