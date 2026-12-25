import { ForbiddenException } from '@nestjs/common';
import type { RequestUser } from './current-user.decorator';

/** Durée de la preuve : au-delà, le code est à redonner. */
export const DUREE_PREUVE_MS = 12 * 60 * 60_000;
/** Âge maximal de la connexion au panel pour activer la double authentification. */
export const CONNEXION_RECENTE_MS = 10 * 60_000;

/** Code donné il y a moins de 12 heures. */
export function preuveValable(
  le: Date | null | undefined,
  maintenant = Date.now(),
): boolean {
  return !!le && maintenant - le.getTime() < DUREE_PREUVE_MS;
}

/**
 * Double authentification d'une SESSION (PANEL_V3 §6.3) : le compte l'a activée
 * et cette session-ci, toujours ouverte, l'a été avec un code à six chiffres de
 * moins de 12 heures (`user.mfa`, relu en base par JwtStrategy). Un jeton du
 * launcher, ou une session ouverte avant l'activation, ne suffit pas.
 */
export type RaisonDoubleAuth =
  /** Le compte n'a pas la double authentification. */
  | 'a_activer'
  /** Il l'a, mais cette session est fermée, sans code, ou son code a plus de 12 heures. */
  | 'a_refaire';

/** Ce qui manque à cette session, null si tout y est. `activee` : relu en base. */
export function manqueDoubleAuth(
  user: RequestUser,
  activee: boolean,
): RaisonDoubleAuth | null {
  if (!activee) return 'a_activer';
  return user.mfa === true ? null : 'a_refaire';
}

const MESSAGES: Record<RaisonDoubleAuth, string> = {
  a_activer:
    'Active la double authentification dans Réglages, puis reconnecte-toi avec ton code.',
  a_refaire: 'Déconnecte-toi, puis reconnecte-toi au panel avec ton code.',
};

/** Refus commun, que le panel reconnaît à `code` et `raison`. */
export function refusDoubleAuth(raison: RaisonDoubleAuth): ForbiddenException {
  return new ForbiddenException({
    statusCode: 403,
    error: 'Forbidden',
    code: 'DOUBLE_AUTH_REQUISE',
    raison,
    message: MESSAGES[raison],
  });
}

/**
 * Activer la double authentification : seulement juste après une connexion au
 * panel par Discord. Un jeton volé (launcher, ou session prolongée) ne doit pas
 * pouvoir y mettre le téléphone de quelqu'un d'autre.
 */
export function exigerConnexionRecente(
  user: RequestUser,
  maintenant = Date.now(),
): void {
  if (user.panelLe && maintenant - user.panelLe < CONNEXION_RECENTE_MS) return;
  throw new ForbiddenException({
    statusCode: 403,
    error: 'Forbidden',
    code: 'CONNEXION_RECENTE_REQUISE',
    message:
      'Par sécurité, reconnecte-toi d’abord : déconnecte-toi du panel, reconnecte-toi avec Discord, puis réessaie dans les 10 minutes.',
  });
}
