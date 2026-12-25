import { FUSEAU } from '@/lib/candidature';
import type { LigneBrute } from './types';

/** Lignes gardées dans la page, comme dans l'API. */
export const LIGNES_GARDEES = 2_000;

export type GenreLigne = 'normal' | 'avert' | 'erreur' | 'panel';

/** Ligne prête à afficher : préparée une fois, jamais modifiée ensuite. */
export interface Ligne {
  n: number;
  heure: string;
  genre: GenreLigne;
  source: string;
  texte: string;
  /** Suite d'une erreur, sans heure ni source : sa cause, ou sa pile d'appels (discrète). */
  suite: 'cause' | 'pile' | null;
  /** Repère au-dessus de la ligne : changement de jour, lignes manquantes, redémarrage. */
  repere: string | null;
}

const HEURE = new Intl.DateTimeFormat('fr-FR', {
  timeZone: FUSEAU,
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
});
const JOUR = new Intl.DateTimeFormat('fr-FR', {
  timeZone: FUSEAU,
  weekday: 'long',
  day: 'numeric',
  month: 'long',
});

/** Codes du terminal (ANSI) et de Minecraft (§a, §x…). Le plugin et l'API les retirent déjà. */
// eslint-disable-next-line no-control-regex
const COULEURS = /\u001b\[[0-9;?]*[ -/]*[@-~]|§[0-9a-fk-orx]/gi;
/** Caractères de contrôle, et ceux qui inversent le sens de lecture : une ligne se lit comme elle est écrite. */
// eslint-disable-next-line no-control-regex
const INVISIBLES = /[\u0000-\u001f\u007f-\u009f\u200e\u200f\u202a-\u202e\u2066-\u2069]/g;

const PILE = /^\s*(at \S+\(|\.{3} \d+ (more|common))/;
const CAUSE = /^\s*((Caused by|Suppressed): |[\w.$]+(Exception|Error|Throwable)\b)/;

export function nettoyer(texte: string): string {
  return texte.replace(COULEURS, '').replace(INVISIBLES, ' ');
}

function genre(l: LigneBrute, texte: string): GenreLigne {
  const niveau = l.niveau.toUpperCase();
  if (niveau === 'ERROR' || niveau === 'FATAL') return 'erreur';
  if (niveau === 'WARN') return 'avert';
  // La source est contrôlée : un joueur qui écrit « [panel] » dans le chat ne passe pas pour l'équipe.
  if (l.source === 'RebornConsole' && texte.startsWith('[panel] ')) return 'panel';
  return 'normal';
}

/**
 * Met en forme les lignes reçues. `avant` : dernière ligne déjà reçue ;
 * `repere` : à poser au-dessus de la première (« Le serveur a redémarré »).
 */
export function preparer(brutes: LigneBrute[], avant: LigneBrute | null, repere: string | null): Ligne[] {
  let precedente = avant;
  let jour = avant ? JOUR.format(avant.t) : '';
  return brutes.map((l, i) => {
    const texte = nettoyer(l.texte);
    const leJour = precedente && l.t - precedente.t < 1_000 ? jour : JOUR.format(l.t);
    const manquantes = precedente ? l.n - precedente.n - 1 : 0;
    const reperes = [
      i === 0 ? repere : null,
      jour && leJour !== jour ? leJour.charAt(0).toUpperCase() + leJour.slice(1) : null,
      manquantes > 0 ? (manquantes > 1 ? `${manquantes} lignes non reçues` : '1 ligne non reçue') : null,
    ].filter(Boolean);
    const memeMessage = precedente?.source === l.source && precedente.t === l.t && precedente.niveau === l.niveau;
    const suite = !memeMessage ? null : PILE.test(texte) ? 'pile' : CAUSE.test(texte) ? 'cause' : null;
    precedente = l;
    jour = leJour;
    return {
      n: l.n,
      heure: HEURE.format(l.t),
      genre: genre(l, texte),
      source: nettoyer(l.source),
      texte,
      suite,
      repere: reperes.length ? reperes.join(' · ') : null,
    };
  });
}

export const MOT_GENRE: Partial<Record<GenreLigne, string>> = { avert: 'Alerte', erreur: 'Erreur' };

/** Texte d'une ligne pour le presse-papiers, comme elle se lit à l'écran. */
export function enTexte(l: Ligne): string {
  if (l.suite) return l.texte;
  return [l.heure, MOT_GENRE[l.genre], l.source, l.texte].filter(Boolean).join(' ');
}

export function estAlerte(l: Ligne): boolean {
  return l.genre === 'avert' || l.genre === 'erreur';
}

/** Lignes de `lignes` arrivées après `repere` (toutes s'il n'y est plus). */
export function depuis(lignes: readonly Ligne[], repere: Ligne | undefined): number {
  return repere ? lignes.length - 1 - lignes.lastIndexOf(repere) : lignes.length;
}

const TAILLE_BLOC = 50;

/**
 * Lignes groupées par numéro (50 par bloc) : quand de nouvelles arrivent, seuls
 * le premier et le dernier bloc changent, et le navigateur ne dessine que les
 * blocs visibles.
 */
export function enBlocs(lignes: readonly Ligne[]): Ligne[][] {
  const blocs: Ligne[][] = [];
  let cle = -1;
  for (const l of lignes) {
    const c = Math.floor(l.n / TAILLE_BLOC);
    if (c !== cle) {
      blocs.push([]);
      cle = c;
    }
    blocs[blocs.length - 1]!.push(l);
  }
  return blocs;
}
