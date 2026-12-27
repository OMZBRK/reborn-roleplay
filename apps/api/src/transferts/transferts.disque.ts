import { BadRequestException } from '@nestjs/common';
import { createHash } from 'node:crypto';
import { open, rename, rm } from 'node:fs/promises';
import type { Readable } from 'node:stream';
import { pipeline } from 'node:stream/promises';
import { refusContenu, TETE } from './transferts.config';

/**
 * Écrit un corps de requête en flux, sans jamais le garder en mémoire, dans
 * `<chemin>.part`, renommé une fois le contenu contrôlé : un fichier sans
 * `.part` est donc toujours complet. Rien ne reste après un échec. Renvoie
 * l'empreinte SHA-256.
 */
export async function recevoir(
  corps: Readable,
  chemin: string,
  { nom, taille }: { nom: string; taille: number },
  signal: AbortSignal,
): Promise<string> {
  const part = `${chemin}.part`;
  const hash = createHash('sha256');
  let recu = 0;
  let tete = Buffer.alloc(0);
  try {
    const sortie = await open(part, 'w');
    await pipeline(
      corps,
      async function* (morceaux: AsyncIterable<Buffer>) {
        for await (const morceau of morceaux) {
          recu += morceau.length;
          if (recu > taille) throw tailleDifferente(nom);
          if (tete.length < TETE)
            tete = Buffer.concat([tete, morceau]).subarray(0, TETE);
          hash.update(morceau);
          yield morceau;
        }
      },
      sortie.createWriteStream(),
      { signal },
    );
    if (recu !== taille) throw tailleDifferente(nom);
    const refus = refusContenu(nom, tete);
    if (refus) throw new BadRequestException(refus);
    await rename(part, chemin);
    return hash.digest('hex');
  } catch (err) {
    await rm(part, { force: true });
    throw err;
  }
}

export const tailleDifferente = (nom: string) =>
  new BadRequestException(
    `« ${nom} » a changé depuis l’ajout. Retire-le, puis ajoute-le à nouveau.`,
  );
