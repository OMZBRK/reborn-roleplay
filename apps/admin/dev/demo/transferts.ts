/**
 * Transferts simulés du mode démo. Le grade choisit ce que l'on voit
 * (Administrateur : l'onglet « Tous » ; Testeur : rien reçu, rien envoyé), et
 * chaque autre cas s'ouvre par l'adresse :
 *
 *   /transferts?cas=vide      rien reçu, rien envoyé
 *   /transferts?cas=plein     plus de place pour moi : l'API refuse un envoi de plus
 *   /transferts?cas=coupure   la connexion tombe une fois en plein envoi, « Réessayer » reprend
 *   /transferts?cas=refus     l'API refuse un .jar (session sans code à six chiffres)
 *   /transferts?cas=panne     l'API ne répond pas
 *
 * Mêmes formes que l'API (apps/api/src/transferts), qui seule fait foi.
 */

import { estStaff, rangGrade } from '@/lib/libelles';
import type { Role } from '@/lib/types';
import {
  estJar,
  type Contact,
  type Envoi,
  type FichierEnvoye,
  type Limites,
  type Personne,
  type Transferts,
} from '@/components/transferts/types';
import { RefusContenu } from './contenu';
import { COMPTES, H, J, MIN, avant, comptePar } from './scene';

export const KO = 1024;
export const MO = 1024 * KO;
const GO = 1024 * MO;

export const cas = () => new URLSearchParams(window.location.search).get('cas');
const attendre = (ms: number) => new Promise((ok) => setTimeout(ok, ms));

const LIMITES: Limites = {
  fichierMax: 100 * MO,
  envoiMax: 300 * MO,
  fichiersMax: 10,
  destinatairesMax: 20,
  messageMax: 500,
  jours: 7,
  personneMax: GO,
  extensions:
    'bbmodel json mcmeta obj mtl gltf glb fbx blend emotecraft png jpg jpeg webp gif psd aseprite ogg wav mp3 schem litematic nbt txt md yml yaml csv pdf zip jar'.split(' '),
  jarAvecDoubleAuth: true,
};

export const personne = (pseudo: string, grade?: Role): Personne => {
  const c = comptePar(pseudo);
  return { id: c.id, pseudo: c.pseudo, uuid: c.uuid, grade: grade ?? c.role };
};

let numero = 0;
const empreinte = (nom: string) =>
  Array.from({ length: 64 }, (_, i) => ((nom.charCodeAt(i % nom.length) * (i + 7)) % 16).toString(16)).join('');

/** `a` : destinataires, avec ce qu'ils ont fait ; vide : toute l'équipe. */
export function envoi(
  de: string,
  a: Record<string, 'attente' | 'telecharge' | 'confirme'>,
  fichiers: Array<[nom: string, taille: number]>,
  ilYa: number,
  reste: Partial<Envoi> = {},
): Envoi {
  const id = `tr-${++numero}`;
  return {
    id,
    etat: 'DISPONIBLE',
    fin: null,
    message: null,
    equipe: Object.keys(a).length === 0,
    envoyeLe: avant(ilYa),
    expireLe: avant(ilYa - 7 * J),
    effaceLe: null,
    expediteur: personne(de),
    fichiers: fichiers.map(([nom, taille], i) => ({ id: `${id}-${i}`, nom, taille, sha256: empreinte(nom) })),
    destinataires: Object.entries(a).map(([pseudo, fait]) => ({
      ...personne(pseudo),
      actif: estStaff(comptePar(pseudo).role),
      telechargeLe: fait === 'attente' ? null : avant(ilYa / 2),
      confirmeLe: fait === 'confirme' ? avant(ilYa / 3) : null,
    })),
    moi: null,
    ...reste,
  };
}

export const efface = (fin: Envoi['fin'], ilYa: number): Partial<Envoi> => ({ etat: 'EFFACE', fin, effaceLe: avant(ilYa) });

export const ENVOIS: Envoi[] = [
  // Reçus (Plume_ n'est plus dans l'équipe)
  envoi('Mokuren', { Kenzo: 'attente' }, [['kirin_v4.bbmodel', 3.4 * MO], ['kirin_v4_atlas.png', 412 * KO]], 2 * H, {
    message: 'La tête est refaite et les cornes sont plus fines. Dis-moi si l’échelle te va en jeu.',
  }),
  envoi('Sekko', { Kenzo: 'telecharge', Asuka: 'attente' }, [['combat-essai-0.9.2.jar', 80 * MO]], 26 * H, {
    message: 'Version d’essai du combat, pour le serveur de développement seulement.',
  }),
  envoi('Encre', { Kenzo: 'attente', Kaname: 'confirme', Plume_: 'attente' }, [['affiche_alpha_calques.psd', 61 * MO], ['affiche_alpha_1920x1080.png', 2.7 * MO]], 6 * J + 19 * H),
  envoi('Hanashi', {}, [['Récit d’ouverture, relu et corrigé.pdf', 1.2 * MO], ['voix_intro.ogg', 5.8 * MO]], 3 * J, {
    message: 'Pour ceux qui veulent relire avant samedi.',
  }),
  envoi('Torii', { Kenzo: 'confirme' }, [['dojo_sud.schem', 640 * KO]], 9 * J, efface('RECUPERE', 6 * J)),
  envoi('Tsukiko', { Kenzo: 'attente' }, [['decors_festival.zip', 48 * MO]], 19 * J, efface('EXPIRE', 12 * J)),
  // Envoyés
  envoi('Kenzo', { Mokuren: 'confirme', Encre: 'telecharge', Rokuro: 'attente', Plume_: 'attente' }, [['references_kunai.zip', 22 * MO], ['consignes.md', 3 * KO]], 5 * H, {
    message: 'Les références pour les armes de l’alpha.',
  }),
  envoi('Kenzo', { Hanashi: 'attente' }, [['plan_konoha_annote.png', 7.9 * MO]], 40 * MIN),
  envoi('Kenzo', {}, [['Charte des annonces.pdf', 900 * KO]], 4 * J),
  envoi('Kenzo', { Sekko: 'confirme', Mokuren: 'confirme' }, [['sons_menu.zip', 14 * MO]], 8 * J, efface('RECUPERE', 5 * J)),
  envoi('Kenzo', { Kaname: 'attente' }, [['logo_brouillon.psd', 35 * MO]], 11 * J, efface('RETIRE', 11 * J)),
  // Entre les autres : visibles de la Direction seulement
  envoi('Torii', { Sumire: 'telecharge' }, [['quartier_est.litematic', 4.1 * MO]], 12 * H),
  envoi('Raijin', { Shizune_: 'attente', Asuka: 'confirme' }, [['budget_2027.csv', 18 * KO]], 2 * J),
];

/** Mon côté d'un envoi : la première pièce de l'affiche est déjà prise, le reste suit `telechargeLe`. */
const telecharges = new Map<string, Set<string>>();
function vuPar(e: Envoi, moi: string): Envoi {
  const d = e.destinataires.find((x) => x.pseudo === moi);
  if (!d) return e;
  if (!telecharges.has(e.id)) {
    const pris = d.telechargeLe ? e.fichiers : e.fichiers.filter((f) => f.nom.endsWith('.psd'));
    telecharges.set(e.id, new Set(pris.map((f) => f.id)));
  }
  return { ...e, moi: { telecharges: [...telecharges.get(e.id)!], confirmeLe: d.confirmeLe } };
}

const poidsDe = (l: Envoi[]) =>
  l.filter((e) => e.etat !== 'EFFACE').flatMap((e) => e.fichiers).reduce((n, f) => n + f.taille, 0);

function lister(moi: string, grade: Role, gerer: boolean): Transferts {
  const visibles = cas() === 'vide' || grade === 'TESTEUR' ? ENVOIS.filter((e) => e.id.startsWith('neuf')) : ENVOIS;
  const envois = visibles
    .filter((e) => e.etat !== 'PREPARATION')
    .sort((a, b) => b.envoyeLe!.localeCompare(a.envoyeLe!))
    .map((e) => vuPar(e, moi));
  const envoyes = envois.filter((e) => e.expediteur.pseudo === moi);
  const recus = envois.filter((e) => !envoyes.includes(e) && (e.moi || e.equipe));
  return {
    limites: LIMITES,
    utilise: cas() === 'plein' ? 1_010 * MO : poidsDe(envoyes),
    recus,
    envoyes,
    ...(gerer && {
      autres: envois.filter((e) => !envoyes.includes(e) && !recus.includes(e)),
      total: { utilise: cas() === 'plein' ? 4.8 * GO : poidsDe(visibles), max: 5 * GO },
    }),
  };
}

let coupee = false;
/** Progression d'un fichier de la démo : deux secondes environ. */
export async function envoiDemo(fichier: Blob, onProgres: (octets: number) => void, signal: AbortSignal) {
  for (let i = 1; i <= 25; i++) {
    await attendre(80);
    signal.throwIfAborted();
    onProgres((fichier.size * i) / 25);
    if (cas() === 'coupure' && !coupee && i === 15) {
      coupee = true;
      throw new TypeError('Coupure simulée');
    }
  }
}

export async function transfertsDemo(
  methode: string,
  seg: string[],
  corps: Record<string, unknown> | undefined,
  peut: (capacite: string) => boolean,
  grade: Role,
  moi: string,
): Promise<unknown> {
  const refuser = (status: number, message: string): never => {
    throw new RefusContenu(status, message);
  };
  if (!peut('transferts.utiliser')) refuser(403, 'Réservé à l’équipe (mode démo).');
  if (cas() === 'panne') refuser(503, 'Le serveur ne répond pas. Réessaie dans un instant.');
  const [, , id, geste, fid] = seg;
  const liste = lister(moi, grade, peut('transferts.gerer'));

  if (!id && methode === 'GET') return liste;
  if (id === 'compteur') {
    const attendus = liste.recus.filter((e) => e.etat === 'DISPONIBLE' && e.moi && !e.moi.confirmeLe);
    return {
      aRecuperer: attendus.length,
      bientot: attendus.filter((e) => Date.parse(e.expireLe!) - Date.now() < J).length,
    };
  }
  if (id === 'destinataires') {
    return COMPTES.filter((c) => c.pseudo !== moi && rangGrade(c.role) > rangGrade('WHITELISTED'))
      .sort((a, b) => rangGrade(b.role) - rangGrade(a.role) || a.pseudo.localeCompare(b.pseudo, 'fr'))
      .map((c): Contact => ({ ...personne(c.pseudo), discord: c.pseudo !== 'Mochi' }));
  }
  if (!id) {
    if (cas() === 'plein') refuser(409, 'Tu as déjà 1 Go en cours, pour 1 Go au plus. Retire un envoi, ou attends qu’il soit récupéré.');
    const fichiers = corps?.fichiers as Array<Pick<FichierEnvoye, 'nom' | 'taille'>>;
    if (cas() === 'refus' && fichiers.some((f) => estJar(f.nom)))
      refuser(403, 'Déconnecte-toi, puis reconnecte-toi au panel avec ton code.');
    const ids = (corps?.destinataires as string[] | undefined) ?? [];
    const pour = COMPTES.filter((c) => ids.includes(c.id)).map((c) => [c.pseudo, 'attente'] as const);
    const neuf = envoi(moi, Object.fromEntries(pour), fichiers.map((f) => [f.nom, f.taille]), 0, {
      id: `neuf-${numero + 1}`,
      etat: 'PREPARATION',
      message: (corps?.message as string | undefined) ?? null,
      expediteur: personne(moi, grade),
    });
    ENVOIS.unshift(neuf);
    return neuf;
  }

  const e = ENVOIS.find((x) => x.id === id) ?? refuser(404, 'Envoi introuvable.');
  if (methode === 'DELETE') {
    if (e.etat === 'PREPARATION') ENVOIS.splice(ENVOIS.indexOf(e), 1);
    else Object.assign(e, efface('RETIRE', 0), { effaceLe: new Date().toISOString() });
    return { ok: true };
  }
  if (geste === 'envoyer') {
    return Object.assign(e, {
      etat: 'DISPONIBLE',
      envoyeLe: new Date().toISOString(),
      expireLe: new Date(Date.now() + 7 * J).toISOString(),
    });
  }
  if (geste === 'confirmer') {
    const d = e.destinataires.find((x) => x.pseudo === moi)!;
    d.confirmeLe = new Date().toISOString();
    if (e.destinataires.every((x) => x.confirmeLe || !x.actif)) Object.assign(e, efface('RECUPERE', 0), { effaceLe: d.confirmeLe });
    return vuPar(e, moi);
  }
  const f = e.fichiers.find((x) => x.id === fid) ?? refuser(404, 'Fichier introuvable.');
  if (methode === 'POST') return f;
  await attendre(900);
  telecharges.get(e.id)?.add(f.id);
  return new Response(new Blob([`Fichier de démonstration : ${f.nom}\n`]));
}
