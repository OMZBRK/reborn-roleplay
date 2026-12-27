import { join } from 'node:path';
import { signStaffMedia } from '../staff-messages/staff-media.config';
import { resolvePublicApiUrl, resolveUploadDir } from '../upload/upload.config';

/** Ce que le panel affiche et contrôle avant d'envoyer (GET /admin/avancees). */
export const LIMITES = {
  texteMax: 200,
  titreMax: 120,
  /** Octets. Le panel fabrique la miniature, l'API n'a pas de bibliothèque d'image. */
  miniatureMax: 200 * 1024,
  /** Au-delà, la plus ancienne réalisation part. */
  parMembre: 30,
};
/** Réalisations montrées sur la carte d'un membre. */
export const RECENTES = 4;

/** Même volume que les uploads ; dossier à point, bloqué par main.ts. */
export function resolveAvanceesDir(): string {
  return join(resolveUploadDir(), '.avancees');
}

/**
 * Adresse signée d'une miniature, comme les images des annonces Discord.
 * L'expiration tombe à la fin de l'heure suivante : la page est relue chaque
 * minute, une adresse stable laisse le navigateur garder l'image.
 */
export function adresseMiniature(nom: string, maintenant = Date.now()): string {
  const exp = (Math.floor(maintenant / 3_600_000) + 2) * 3600;
  return `${resolvePublicApiUrl()}/v1/admin/avancees/miniatures/${nom}?exp=${exp}&sig=${signStaffMedia(nom, exp)}`;
}
