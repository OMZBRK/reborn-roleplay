/**
 * Avancées simulées du mode démo. Les fichiers d'une réalisation sont un envoi
 * de la démo des transferts, qui les montre donc aussi. Autres cas, par l'adresse :
 *
 *   /avancees?cas=vide      personne n'a rien indiqué
 *   /avancees?cas=coupure   la connexion tombe une fois en plein envoi, « Réessayer » reprend
 *   /avancees?cas=perdue    la réalisation est jointe, mais sa réponse se perd une fois
 *   /avancees?cas=panne     l'API ne répond pas
 *
 * Mêmes formes que l'API (apps/api/src/avancees), qui seule fait foi.
 */

import { RECENTES, type Avancees, type Membre, type Realisation } from '@/components/avancees/types';
import { estStaff, rangGrade } from '@/lib/libelles';
import type { Role } from '@/lib/types';
import { RefusContenu } from './contenu';
import { COMPTES, H, J, MIN, avant } from './scene';
import { ENVOIS, KO, MO, cas, efface, envoi, personne } from './transferts';

/** Lu à l'ouverture de la page : ce que l'on ajoute ensuite se voit. */
const VIDE = cas() === 'vide';

const TEXTES: Record<string, [texte: string, ilYa: number]> = VIDE ? {} : {
  Kenzo: ['Je prépare l’alpha de Konoha : liste des tests, annonces et planning des essais.', 2 * J],
  Mokuren: ['Le Kirin : il reste les animations de vol et l’éclair de la charge.', 5 * H],
  Torii: ['Les toits du quartier est de Konoha, puis la cour du dojo sud.', 3 * J],
  Sekko: ['Le combat à l’épée sur le serveur de développement. Je cherche deux personnes pour essayer la garde ce soir.', 40 * MIN],
  Encre: ['L’affiche de l’alpha et les icônes des techniques Katon.', 16 * J],
  Hanashi: ['Le récit d’ouverture.', 6 * J],
  Shizune_: ['Le recrutement des examinateurs de janvier.', 12 * J],
};

/** Petit paysage : ciel, astre, deux crêtes. `t` : teinte. */
const paysage = (t: number, soleil: number) =>
  `data:image/svg+xml,${encodeURIComponent(
    `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 480 360"><rect width="480" height="360" fill="hsl(${t} 45% 62%)"/><circle cx="${soleil}" cy="120" r="46" fill="hsl(${t + 40} 80% 86%)"/><path d="M0 230 90 150 170 215 270 110 380 220 480 160V360H0Z" fill="hsl(${t} 35% 38%)"/><path d="M0 300 120 235 230 290 350 225 480 285V360H0Z" fill="hsl(${t} 40% 20%)"/></svg>`,
  )}`;

interface Ligne {
  id: string;
  pseudo: string;
  titre: string;
  creeLe: string;
  miniature: string | null;
  envoiId: string | null;
}

let numero = 0;
function faite(
  pseudo: string,
  titre: string,
  ilYa: number,
  miniature: string | null,
  fichiers: Array<[nom: string, taille: number]> = [],
): Ligne {
  const e = fichiers.length > 0 ? envoi(pseudo, {}, fichiers, ilYa, { message: titre }) : null;
  if (e) ENVOIS.push(e);
  return { id: `re-${++numero}`, pseudo, titre, creeLe: avant(ilYa), miniature, envoiId: e?.id ?? null };
}

/** De la plus récente à la plus ancienne. */
const FAITES: Ligne[] = VIDE ? [] : [
  faite('Mokuren', 'Le Kirin, tête et cornes', 6 * H, paysage(210, 350), [['kirin_v5.bbmodel', 3.6 * MO], ['kirin_v5.png', 481 * KO]]),
  faite('Sekko', 'Garde et parade à l’épée', 20 * H, null, [['combat-essai-0.9.3.jar', 80 * MO]]),
  faite('Kenzo', 'Plan de Konoha annoté pour les builders', 30 * H, paysage(95, 120), [['plan_konoha_annote.png', 7.9 * MO], ['consignes.md', 3 * KO]]),
  faite('Torii', 'Dojo sud, première version', 2 * J, paysage(20, 240), [['dojo_sud.schem', 640 * KO], ['dojo_sud_vue.png', 2.1 * MO]]),
  faite('Tsukiko', 'Ambiance du festival', 4 * J, null, [['festival_nuit.ogg', 5.2 * MO]]),
  faite('Mokuren', 'Kunai à trois lames', 9 * J, paysage(280, 90)),
  faite('Encre', 'Affiche de l’alpha, version 2', 16 * J, paysage(345, 380)),
  faite('Encre', 'Icônes Katon', 18 * J, paysage(12, 160)),
  faite('Mokuren', 'Loup blanc', 21 * J, paysage(190, 200)),
  faite('Encre', 'Bannière du Discord', 24 * J, paysage(230, 300)),
  faite('Encre', 'Logo de la guilde des marchands', 30 * J, null),
  faite('Encre', 'Cartes des villages', 41 * J, paysage(60, 100)),
  faite('Mokuren', 'Sac à dos de mission', 44 * J, paysage(35, 330)),
  faite('Mokuren', 'Shuriken', 52 * J, paysage(150, 260)),
];

function presenter({ id, titre, creeLe, miniature, envoiId }: Ligne): Realisation {
  const e = ENVOIS.find((x) => x.id === envoiId && x.etat === 'DISPONIBLE');
  return { id, titre, creeLe, miniature, fichiers: e?.fichiers ?? [], envoiId: e?.id ?? null, expireLe: e?.expireLe ?? null };
}
const de = (pseudo: string) => FAITES.filter((l) => l.pseudo === pseudo).map(presenter);

function membre(pseudo: string, grade?: Role): Membre {
  const [texte, ilYa] = TEXTES[pseudo] ?? ['', 0];
  return { ...personne(pseudo, grade), texte, depuis: texte ? avant(ilYa) : null, realisations: de(pseudo).slice(0, RECENTES + 1) };
}

let perdue = false;

export function avanceesDemo(
  methode: string,
  seg: string[],
  corps: Record<string, unknown> | undefined,
  peut: (capacite: string) => boolean,
  grade: Role,
  moi: string,
): unknown {
  const refuser = (status: number, message: string): never => {
    throw new RefusContenu(status, message);
  };
  if (!peut('panel.acceder')) refuser(403, 'Réservé à l’équipe (mode démo).');
  if (cas() === 'panne') refuser(503, 'Le serveur ne répond pas. Réessaie dans un instant.');
  const [, , quoi, id] = seg;

  if (!quoi) {
    const liste: Avancees = {
      moi: membre(moi, grade),
      equipe: COMPTES.filter((c) => c.pseudo !== moi && estStaff(c.role))
        .map((c) => membre(c.pseudo))
        .sort(
          (a, b) =>
            (b.depuis ?? '').localeCompare(a.depuis ?? '') ||
            rangGrade(b.grade) - rangGrade(a.grade) ||
            a.pseudo.localeCompare(b.pseudo, 'fr'),
        ),
      limites: { texteMax: 200, titreMax: 120, miniatureMax: 200 * KO, parMembre: 30 },
    };
    return liste;
  }
  if (quoi === 'membres') return de(COMPTES.find((c) => c.id === id)!.pseudo);
  if (quoi === 'moi' && methode === 'PATCH') {
    TEXTES[moi] = [String(corps?.texte).trim(), 0];
    return membre(moi, grade);
  }
  if (quoi === 'moi') {
    const f = corps as unknown as FormData;
    const envoiId = String(f.get('envoiId'));
    if (FAITES.some((l) => l.envoiId === envoiId)) refuser(409, 'Ces fichiers sont déjà joints à une réalisation.');
    const image = f.get('miniature') as File | null;
    FAITES.unshift({
      id: `re-${++numero}`,
      pseudo: moi,
      titre: String(f.get('titre')),
      creeLe: new Date().toISOString(),
      miniature: image && URL.createObjectURL(image),
      envoiId,
    });
    if (cas() === 'perdue' && !perdue) {
      perdue = true;
      throw new TypeError('Réponse perdue (simulée)');
    }
    return presenter(FAITES[0]!);
  }
  const l = FAITES.find((x) => x.id === id) ?? refuser(404, 'Cette réalisation n’existe plus.');
  if (l.pseudo !== moi && !peut('grades.changer')) refuser(403, 'Tu ne peux retirer que tes propres réalisations.');
  FAITES.splice(FAITES.indexOf(l), 1);
  const e = ENVOIS.find((x) => x.id === l.envoiId);
  if (e) Object.assign(e, efface('RETIRE', 0));
  return { ok: true };
}
