import { BadRequestException, Injectable } from '@nestjs/common';
import { createHash, randomUUID } from 'node:crypto';
import type { Stats } from 'node:fs';
import {
  mkdir,
  readdir,
  readFile,
  rename,
  rm,
  stat,
  writeFile,
} from 'node:fs/promises';
import { join } from 'node:path';
import {
  signatureValable,
  signStaffMedia,
} from '../staff-messages/staff-media.config';
import { resolvePublicApiUrl, resolveUploadDir } from '../upload/upload.config';
import type { TuileDto } from './dto/carte.dto';

/** Autant que RebornConsole en garde (Tuiles.java), par serveur. */
export const TUILES_MAX = 2_000;
export const PNG_MAX = 400 * 1024;
/** Signature PNG, puis bloc IHDR : 256 × 256 pixels. */
const EN_TETE_PNG = Buffer.from(
  '89504e470d0a1a0a0000000d494844520000010000000100',
  'hex',
);
const FICHIER = /^(-?\d{1,6})_(-?\d{1,6})\.png$/;
/** À côté des tuiles : le nom du monde, que l'empreinte du dossier ne dit pas. */
const FICHIER_NOM = 'monde.txt';
const JOUR_S = 24 * 3600;

export interface Tuile {
  x: number;
  z: number;
  /** Change avec l'image. */
  v: string;
}

interface Monde {
  /** Null si son fichier manque ou est abîmé, jusqu'à ce que le serveur annonce ce monde ou en envoie une tuile. */
  nom: string | null;
  /** Par nom de fichier. */
  tuiles: Map<string, Tuile>;
}

interface Carte {
  /** Par empreinte. */
  mondes: Map<string, Monde>;
  /** Change avec chaque tuile, et au redémarrage de l'API. */
  empreinte: string;
}

/** Nom de dossier d'un monde, quel que soit son nom. */
export const empreinteMonde = (nom: string) =>
  createHash('sha256').update(nom).digest('hex').slice(0, 16);

const signee = (serveur: string, empreinte: string) =>
  `carte/${serveur}/${empreinte}`;

/**
 * Adresse signée des images d'un monde, où la page met {x}, {z} et {v}. Une
 * seule signature par monde, la même toute la journée : le navigateur garde
 * ses images.
 */
export function adresseTuiles(
  serveur: string,
  empreinte: string,
  maintenant = Date.now(),
): string {
  const exp = (Math.floor(maintenant / 1000 / JOUR_S) + 2) * JOUR_S;
  const sig = signStaffMedia(signee(serveur, empreinte), exp);
  return `${resolvePublicApiUrl()}/v1/admin/carte/${serveur}/tuiles/${empreinte}/{x}_{z}.png?v={v}&exp=${exp}&sig=${sig}`;
}

/**
 * Images de la carte, `<uploads>/.cartes/<serveur>/<empreinte du monde>/<tx>_<tz>.png`.
 * Le dossier fait foi : la version d'une tuile est la date de son fichier, il
 * n'y a pas d'index à tenir ni à réparer. Il n'est lu qu'une fois, puis suivi en
 * mémoire (une seule instance de l'API).
 */
@Injectable()
export class TuilesService {
  private readonly dossier = join(resolveUploadDir(), '.cartes');
  private readonly cartes = new Map<string, Promise<Carte>>();

  /** `annonces` : mondes que le serveur dit avoir, pour rendre le sien à un dossier qui a perdu son nom. */
  async carte(serveur: string, annonces: string[] = []): Promise<Carte> {
    let lecture = this.cartes.get(serveur);
    if (!lecture) {
      lecture = lire(join(this.dossier, serveur));
      this.cartes.set(serveur, lecture);
      // Disque illisible : le prochain appel réessaie.
      lecture.catch(() => this.cartes.delete(serveur));
    }
    const carte = await lecture;
    for (const nom of annonces) {
      const empreinte = empreinteMonde(nom);
      const monde = carte.mondes.get(empreinte);
      if (!monde || monde.nom) continue;
      monde.nom = nom;
      // La page n'a pas encore reçu ces tuiles.
      carte.empreinte = randomUUID();
      await ecrire(join(this.dossier, serveur, empreinte, FICHIER_NOM), nom);
    }
    return carte;
  }

  async ranger(
    serveur: string,
    { monde, tx, tz, png }: TuileDto,
  ): Promise<void> {
    const image = Buffer.from(png, 'base64');
    if (
      image.length > PNG_MAX ||
      !image.subarray(0, EN_TETE_PNG.length).equals(EN_TETE_PNG)
    ) {
      throw new BadRequestException(
        `png : image PNG de 256 × 256 pixels attendue, ${PNG_MAX / 1024} Ko au plus.`,
      );
    }
    const carte = await this.carte(serveur);
    const empreinte = empreinteMonde(monde);
    const dossier = join(this.dossier, serveur, empreinte);
    const nom = `${tx}_${tz}.png`;
    const fichier = join(dossier, nom);
    const connu = carte.mondes.get(empreinte);
    if (connu?.tuiles.has(nom)) {
      // « Dessiner » renvoie aussi celles qui n'ont pas changé.
      const ancienne = await readFile(fichier).catch(() => null);
      if (ancienne?.equals(image)) return;
    } else {
      let total = 0;
      for (const m of carte.mondes.values()) total += m.tuiles.size;
      if (total >= TUILES_MAX) {
        throw new BadRequestException(
          `Limite atteinte : ${TUILES_MAX} tuiles de carte par serveur.`,
        );
      }
    }
    await mkdir(dossier, { recursive: true });
    if (!connu?.nom) await ecrire(join(dossier, FICHIER_NOM), monde);
    await ecrire(fichier, image);
    const v = version(await stat(fichier));
    // Relu : une autre tuile a pu ouvrir ce monde pendant l'écriture.
    const tuiles =
      carte.mondes.get(empreinte)?.tuiles ?? new Map<string, Tuile>();
    carte.mondes.set(empreinte, { nom: monde, tuiles });
    tuiles.set(nom, { x: tx, z: tz, v });
    carte.empreinte = randomUUID();
  }

  /** Fichier d'une tuile, null si l'adresse n'est pas une des nôtres. */
  chemin(
    serveur: string,
    empreinte: string,
    fichier: string,
    exp: number,
    sig: string,
  ): string | null {
    // Le serveur et le monde viennent de l'adresse signée ; le nom du fichier, non.
    return signatureValable(signee(serveur, empreinte), exp, sig) &&
      FICHIER.test(fichier)
      ? join(this.dossier, serveur, empreinte, fichier)
      : null;
  }
}

async function lire(racine: string): Promise<Carte> {
  await mkdir(racine, { recursive: true });
  const mondes = new Map<string, Monde>();
  for (const entree of await readdir(racine, { withFileTypes: true })) {
    if (!entree.isDirectory()) continue;
    const dossier = join(racine, entree.name);
    const tuiles = new Map<string, Tuile>();
    for (const nom of await readdir(dossier)) {
      const fichier = join(dossier, nom);
      const [, x, z] = FICHIER.exec(nom) ?? [];
      if (x) {
        const v = version(await stat(fichier));
        tuiles.set(nom, { x: Number(x), z: Number(z), v });
      } else if (nom.endsWith('.tmp')) {
        // L'API s'est arrêtée pendant une écriture.
        await rm(fichier, { force: true });
      }
    }
    const nom = await readFile(join(dossier, FICHIER_NOM), 'utf8').catch(
      () => '',
    );
    mondes.set(entree.name, {
      nom: empreinteMonde(nom) === entree.name ? nom : null,
      tuiles,
    });
  }
  return { mondes, empreinte: randomUUID() };
}

const version = (s: Stats) => Math.floor(s.mtimeMs).toString(36);

/** Écrit à côté, puis renomme : une lecture ne voit jamais une image à moitié écrite. */
async function ecrire(fichier: string, contenu: Buffer | string) {
  const tmp = `${fichier}.${randomUUID()}.tmp`;
  try {
    await writeFile(tmp, contenu);
    await rename(tmp, fichier);
  } catch (e) {
    await rm(tmp, { force: true });
    throw e;
  }
}
