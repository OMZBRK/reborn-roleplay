import { extname, join } from 'node:path';
import { resolveUploadDir } from '../upload/upload.config';

/**
 * Règles des transferts de fichiers entre membres du staff : plafonds, types
 * acceptés, noms, signatures. Fonctions pures, testées dans
 * transferts.config.spec.ts ; un refus est une phrase affichée telle quelle.
 */

const MO = 1024 * 1024;
const GO = 1024 * MO;
export const HEURE_MS = 60 * 60_000;
export const JOUR_MS = 24 * HEURE_MS;

/** Liste fermée : tout le reste est refusé. */
const EXTENSIONS = [
  'bbmodel json mcmeta obj mtl gltf glb fbx blend emotecraft', // modèles
  'png jpg jpeg webp gif psd aseprite', // images
  'ogg wav mp3', // sons
  'schem litematic nbt', // construction
  'txt md yml yaml csv pdf', // textes
  'zip jar', // archives
].flatMap((famille) => famille.split(' '));

/** Ce que le panel affiche et contrôle avant d'envoyer (GET /admin/transferts). */
export const LIMITES = {
  fichierMax: 100 * MO,
  envoiMax: 300 * MO,
  fichiersMax: 10,
  destinatairesMax: 20,
  messageMax: 500,
  jours: 7,
  /** En cours par personne, préparations comprises. */
  personneMax: GO,
  extensions: EXTENSIONS,
  /** Un `.jar` s'exécute : seulement depuis une session ouverte avec un code. */
  jarAvecDoubleAuth: true,
};
/** Tous les envois en cours. */
export const TOTAL_MAX = 5 * GO;
/** Toujours laissé libre : Postgres est sur le même disque. */
export const DISQUE_LIBRE_MIN = 5 * GO;
/** Une préparation jamais envoyée est effacée après ce délai. */
export const PREPARATION_MS = JOUR_MS;
/** Sans dépôt depuis ce délai, elle rend sa place dès que son auteur en crée une autre. */
export const INACTIF_MS = 2 * 60_000;
/** Un envoi effacé reste dans les listes pendant ce délai. */
export const HISTORIQUE_MS = 30 * JOUR_MS;
export const LIGNES_MAX = 100;
/** Créations par compte ; les plafonds de taille n'arrêtent pas une boucle de petits fichiers. */
export const ENVOIS_PAR_HEURE = 30;
/** MP du bot, d'un même expéditeur à un même destinataire ; au-delà, la pastille du menu suffit. */
export const MP_PAR_HEURE = 3;
/** Un corps de 100 Mo doit passer sur une petite connexion (Node : 5 min par défaut). */
export const DELAI_REQUETE_MS = 30 * 60_000;
/** Un fichier que rien ne réclame : plus long qu'un envoi en cours. */
export const ORPHELIN_MS = HEURE_MS;

const NOM_MAX = 120;

/** Même volume que les uploads ; dossier à point, bloqué par main.ts. */
export function resolveTransfertsDir(): string {
  return join(resolveUploadDir(), '.transferts');
}

/** Extension en minuscules, sans le point ; vide s'il n'y en a pas. */
export function extension(nom: string): string {
  return extname(nom).slice(1).toLowerCase();
}

/**
 * Nom affiché : NFC, sans barre, ni caractère de contrôle, invisible ou qui
 * inverse le texte (« exe.png » écrit à l'envers), 120 caractères au plus sans
 * perdre l'extension. Sur le disque, le fichier porte son id.
 */
export function nettoyerNom(brut: string): string {
  const nom = brut
    .normalize('NFC')
    .replace(/[\p{Cc}\p{Cf}\p{Cs}\p{Zl}\p{Zp}]/gu, '')
    .replace(/[\\/]/g, '-')
    .trim();
  const fin = extname(nom).slice(0, NOM_MAX);
  const debut = [...nom.slice(0, nom.length - fin.length)];
  return debut.slice(0, NOM_MAX - fin.length).join('') + fin;
}

/** Ce qui empêche ces fichiers de partir (noms déjà nettoyés), null si tout va bien. */
export function refusFichiers(
  fichiers: ReadonlyArray<{ nom: string; taille: number }>,
): string | null {
  if (fichiers.length === 0) return 'Ajoute au moins un fichier.';
  if (fichiers.length > LIMITES.fichiersMax)
    return `${LIMITES.fichiersMax} fichiers au plus par envoi.`;
  for (const { nom, taille } of fichiers) {
    if (!EXTENSIONS.includes(extension(nom)))
      return `« ${nom} » : ce type de fichier n’est pas accepté.`;
    if (taille < 1) return `« ${nom} » est vide.`;
    if (taille > LIMITES.fichierMax)
      return `« ${nom} » dépasse ${enClair(LIMITES.fichierMax)}.`;
  }
  return tailleTotale(fichiers) > LIMITES.envoiMax
    ? `Un envoi fait ${enClair(LIMITES.envoiMax)} au plus.`
    : null;
}

const PNG = Buffer.from('\x89PNG\r\n\x1a\n', 'latin1');
/** Archive, archive vide, archive en plusieurs parties. */
const ZIP = ['PK\x03\x04', 'PK\x05\x06', 'PK\x07\x08'];
const SIGNATURES: Record<string, (tete: Buffer) => boolean> = {
  png: (tete) => tete.equals(PNG),
  zip: (tete) => ZIP.includes(tete.toString('latin1', 0, 4)),
  jar: (tete) => ZIP.includes(tete.toString('latin1', 0, 4)),
};
/** Octets à lire au début d'un fichier pour `refusContenu`. */
export const TETE = PNG.length;

/** Exécutable renommé, ou contenu qui ne va pas avec l'extension ; null si tout va bien. */
export function refusContenu(nom: string, tete: Buffer): string | null {
  const debut = tete.toString('latin1');
  if (debut.startsWith('MZ') || debut.startsWith('\x7fELF'))
    return `« ${nom} » est un programme : il n’est pas accepté.`;
  return (SIGNATURES[extension(nom)]?.(tete) ?? true)
    ? null
    : `« ${nom} » n’est pas un vrai fichier .${extension(nom)}.`;
}

export function tailleTotale(
  fichiers: ReadonlyArray<{ taille: number }>,
): number {
  return fichiers.reduce((n, f) => n + f.taille, 0);
}

/** « 300 Mo », « 1 Go ». */
export function enClair(octets: number): string {
  return octets >= GO
    ? `${Math.round(octets / GO)} Go`
    : `${Math.round(octets / MO)} Mo`;
}
