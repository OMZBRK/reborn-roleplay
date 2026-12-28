import {
  BadRequestException,
  HttpException,
  PayloadTooLargeException,
  UnsupportedMediaTypeException,
} from '@nestjs/common';
import type { IncomingMessage } from 'node:http';

/**
 * Envoi d'un fichier depuis la page Fichiers : les octets arrivent en corps
 * brut, comme pour les transferts. Un corps JSON s'arrête à 1 Mo (main.ts),
 * soit 750 Ko une fois le fichier écrit en base64.
 */

const MO = 1024 * 1024;

export const LIMITES = {
  /** Un fichier envoyé, gardé en mémoire le temps du contrôle. */
  fichier: 8 * MO,
  /**
   * Un texte de l'éditeur, en octets : au-delà, il ne le rouvrirait plus. Ses
   * guillemets et ses retours à la ligne doublés, il tient dans le corps JSON.
   */
  texte: 400_000,
};

export const tropLourd = (nom: string) =>
  new PayloadTooLargeException(
    `« ${nom} » dépasse ${LIMITES.fichier / MO} Mo, le maximum par fichier.`,
  );

export const texteTropLong = () =>
  new PayloadTooLargeException(
    `Ce texte dépasse ${LIMITES.texte / 1000} Ko, le maximum dans l’éditeur. Envoie-le comme un fichier.`,
  );

/**
 * Les octets d'un envoi. À appeler une fois tous les droits contrôlés : le type
 * et la taille annoncée sont jugés avant de lire quoi que ce soit.
 */
export async function recevoir(
  corps: IncomingMessage,
  nom: string,
): Promise<Buffer> {
  const { 'content-type': type, 'content-length': annonce } = corps.headers;
  // Un corps en application/json aurait déjà été avalé par le parseur de main.ts.
  if (type !== 'application/octet-stream') {
    throw new UnsupportedMediaTypeException(
      'Le fichier doit être envoyé en application/octet-stream.',
    );
  }
  if (Number(annonce) > LIMITES.fichier) throw tropLourd(nom);
  const morceaux: Buffer[] = [];
  let recu = 0;
  try {
    for await (const morceau of corps as AsyncIterable<Buffer>) {
      recu += morceau.length;
      if (recu > LIMITES.fichier) throw tropLourd(nom);
      morceaux.push(morceau);
    }
  } catch (err) {
    if (err instanceof HttpException) throw err;
    throw new BadRequestException(
      `« ${nom} » n’est pas arrivé en entier : rien n’a changé sur le serveur. Renvoie-le.`,
    );
  }
  return Buffer.concat(morceaux, recu);
}
