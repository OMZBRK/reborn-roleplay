import { randomUUID } from 'node:crypto';
import { isAbsolute, join, relative, resolve, sep } from 'node:path';
import { Logger, PayloadTooLargeException } from '@nestjs/common';
import { resolveUploadDir } from '../upload/upload.config';

/**
 * Enregistrement vocal de la candidature v2 (onglet 5, partie RP) —
 * CANDIDATURE_ET_DOUANE.md §2.3, §2.9, Q2.
 *
 * Fichier PRIVÉ : rangé dans `<REBORN_UPLOAD_DIR>/.voix` par défaut (même volume
 * Docker persistant que les uploads, comme `.staff-media`), jamais servi par le
 * `/uploads` public. Seuls l'écoutent le staff, par
 * GET /v1/admin/whitelist/:id/voix (JWT, WHITELIST_REVIEWER), et le candidat
 * lui-même, par GET /v1/whitelist/me/voix. Le fichier est effacé au retrait et
 * 30 jours après la décision finale.
 *
 * Fonctions pures, testées dans voix.config.spec.ts.
 */

/**
 * Types acceptés : ceux de MediaRecorder. WebM ou Ogg en Opus (Windows, macOS
 * 15.4 et plus), MP4 en AAC pour les Mac plus anciens, qui n'écrivent rien
 * d'autre.
 */
export const VOIX_TYPES = ['audio/webm', 'audio/ogg', 'audio/mp4'] as const;
export type VoixType = (typeof VOIX_TYPES)[number];

const EXTENSION: Record<VoixType, string> = {
  'audio/webm': 'webm',
  'audio/ogg': 'ogg',
  'audio/mp4': 'm4a',
};
const TYPE_DE_EXTENSION: Record<string, VoixType> = {
  webm: 'audio/webm',
  ogg: 'audio/ogg',
  m4a: 'audio/mp4',
};

/**
 * Plafond par défaut : 1,5 Mo. Une minute pèse environ 380 Ko à 48 kbit/s
 * (débit demandé par le launcher), et 1,46 Mo à 192 kbit/s, le débit que prend
 * Safari si son encodeur AAC refuse celui demandé : les deux passent. Réglable
 * par `WHITELIST_VOICE_MAX_BYTES`.
 */
export const VOIX_OCTETS_MAX_DEFAUT = 1536 * 1024;
/** En dessous, l'enregistrement est vide ou coupé. */
export const VOIX_OCTETS_MIN = 1024;

/** Nom du fichier stocké : `<uuid v4>.<webm|ogg|m4a>`. Jamais dérivé d'une donnée du client. */
export const VOIX_CLE_RE =
  /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}\.(webm|ogg|m4a)$/;

export function estCleVoix(cle: string | null | undefined): cle is string {
  return typeof cle === 'string' && VOIX_CLE_RE.test(cle);
}

export function voixOctetsMax(env: NodeJS.ProcessEnv = process.env): number {
  const n = Number(env.WHITELIST_VOICE_MAX_BYTES?.trim());
  return Number.isInteger(n) && n >= VOIX_OCTETS_MIN
    ? n
    : VOIX_OCTETS_MAX_DEFAUT;
}

/** Type annoncé par l'en-tête Content-Type, sans paramètres (`audio/webm;codecs=opus` → `audio/webm`). */
export function typeAnnonce(
  contentType: string | undefined | null,
): VoixType | null {
  const base = (contentType ?? '').split(';')[0].trim().toLowerCase();
  return (VOIX_TYPES as readonly string[]).includes(base)
    ? (base as VoixType)
    : null;
}

/**
 * Marques principales admises pour un MP4. Safari 16 à 18.3 écrit `iso5` ; les
 * autres sont les marques courantes d'un MP4 audio ou découpé en fragments.
 * Absentes exprès : `qt  ` (QuickTime), `M4V ` (vidéo), `heic` et `avif` (images).
 */
const MP4_MARQUES: readonly string[] = [
  'M4A ',
  'isom',
  'iso2',
  'iso5',
  'iso6',
  'mp41',
  'mp42',
  'dash',
  'cmfc',
];

/**
 * Boîtes MP4 rangées à la suite dans `buf` : nom de quatre lettres et contenu.
 * S'arrête à la première boîte mal formée ou coupée.
 */
function* boitesMp4(buf: Buffer): Generator<[nom: string, contenu: Buffer]> {
  let i = 0;
  while (i + 8 <= buf.length) {
    let taille = buf.readUInt32BE(i);
    let entete = 8;
    if (taille === 1 && i + 16 <= buf.length) {
      // Taille sur 64 bits, écrite après le nom.
      taille = Number(buf.readBigUInt64BE(i + 8));
      entete = 16;
    } else if (taille === 0) {
      // Dernière boîte : jusqu'à la fin du fichier.
      taille = buf.length - i;
    }
    if (taille < entete || i + taille > buf.length) return;
    yield [
      buf.toString('latin1', i + 4, i + 8),
      buf.subarray(i + entete, i + taille),
    ];
    i += taille;
  }
}

function contenusMp4(parent: Buffer, nom: string): Buffer[] {
  return [...boitesMp4(parent)].filter(([n]) => n === nom).map(([, c]) => c);
}

/**
 * MP4 qui ne contient que du son. Le conteneur sert surtout à la vidéo, avec
 * les mêmes marques : on lit donc aussi le genre de chaque piste
 * (moov > trak > mdia > hdlr), qui doit être `soun`.
 */
function estMp4Audio(buf: Buffer): boolean {
  const [premiere] = boitesMp4(buf);
  if (
    premiere?.[0] !== 'ftyp' ||
    !MP4_MARQUES.includes(premiere[1].toString('latin1', 0, 4))
  )
    return false;
  const pistes = contenusMp4(buf, 'moov').flatMap((moov) =>
    contenusMp4(moov, 'trak'),
  );
  return (
    pistes.length > 0 &&
    pistes.every((trak) => {
      const genres = contenusMp4(trak, 'mdia').flatMap((mdia) =>
        contenusMp4(mdia, 'hdlr').map((h) => h.toString('latin1', 8, 12)),
      );
      return genres.length === 1 && genres[0] === 'soun';
    })
  );
}

/** Type réel, d'après la signature d'octets (le Content-Type du client ne suffit pas). */
export function typeReel(buf: Buffer): VoixType | null {
  // WebM / Matroska : en-tête EBML.
  if (
    buf.length >= 4 &&
    buf[0] === 0x1a &&
    buf[1] === 0x45 &&
    buf[2] === 0xdf &&
    buf[3] === 0xa3
  ) {
    return 'audio/webm';
  }
  // Ogg : « OggS ».
  if (buf.length >= 4 && buf.subarray(0, 4).toString('latin1') === 'OggS')
    return 'audio/ogg';
  // MP4 : « ftyp » aux octets 4 à 7, marque admise, du son seulement.
  if (estMp4Audio(buf)) return 'audio/mp4';
  return null;
}

export function genererCleVoix(type: VoixType): string {
  return `${randomUUID()}.${EXTENSION[type]}`;
}

export function typeDeCle(cle: string): VoixType {
  return TYPE_DE_EXTENSION[cle.slice(cle.lastIndexOf('.') + 1)] ?? 'audio/webm';
}

/**
 * Type renvoyé à l'écoute : celui rangé en base s'il est dans la liste, sinon
 * celui de l'extension. Jamais autre chose qu'un type audio accepté, même si la
 * ligne en base a été modifiée à la main.
 */
export function typeServi(enBase: string | null, cle: string): VoixType {
  return typeAnnonce(enBase) ?? typeDeCle(cle);
}

/**
 * Vrai si `dossier` n'est pas servi par le `/uploads` public : hors du dossier
 * des uploads, ou dans un sous-dossier dont un segment commence par un point
 * (main.ts et express.static ne servent pas ceux-là).
 */
export function dossierVoixPrive(dossier: string, uploadDir: string): boolean {
  const rel = relative(resolve(uploadDir), resolve(dossier));
  if (rel === '') return false;
  if (isAbsolute(rel) || rel === '..' || rel.startsWith(`..${sep}`))
    return true;
  return rel.split(/[\\/]+/).some((segment) => segment.startsWith('.'));
}

/**
 * Dossier privé des voix : `REBORN_VOICE_DIR`, sinon `<REBORN_UPLOAD_DIR>/.voix`.
 * Un `REBORN_VOICE_DIR` qui serait servi publiquement (sous les uploads, sans
 * segment à point) est refusé : retour au dossier par défaut, avec une erreur
 * au démarrage.
 */
export function resolveVoixDir(env: NodeJS.ProcessEnv = process.env): string {
  const defaut = join(resolveUploadDir(env), '.voix');
  const fromEnv = env.REBORN_VOICE_DIR?.trim();
  if (!fromEnv) return defaut;
  if (!dossierVoixPrive(fromEnv, resolveUploadDir(env))) {
    new Logger('VoixConfig').error(
      'REBORN_VOICE_DIR est servi publiquement par /uploads : ignoré, dossier par défaut utilisé.',
    );
    return defaut;
  }
  return fromEnv;
}

/**
 * Lit le corps brut de la requête (octets audio), borné à `max` octets. Le
 * corps JSON global de main.ts ne le touche pas (Content-Type audio/*).
 */
export async function lireCorpsBrut(
  req: AsyncIterable<Buffer | string> & {
    headers?: Record<string, string | string[] | undefined>;
  },
  max: number,
): Promise<Buffer> {
  const trop = () =>
    new PayloadTooLargeException(
      `Enregistrement trop lourd (${Math.floor(max / 1024)} Ko au plus). Refais-le, une minute au plus.`,
    );
  const annonce = Number(req.headers?.['content-length']);
  if (Number.isFinite(annonce) && annonce > max) throw trop();

  const morceaux: Buffer[] = [];
  let total = 0;
  for await (const morceau of req) {
    const b = typeof morceau === 'string' ? Buffer.from(morceau) : morceau;
    total += b.length;
    if (total > max) throw trop();
    morceaux.push(b);
  }
  return Buffer.concat(morceaux, total);
}
