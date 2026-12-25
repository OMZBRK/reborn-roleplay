import { isIPv6 } from 'node:net';

/**
 * Masquage de ce qui passe par la console : adresses IP, jetons, mots de passe
 * (PANEL_V3 §6.1). Le plugin masque déjà avant l'envoi ; l'API recommence sur
 * chaque ligne, chaque retour et chaque commande écrite au journal. Dans le
 * doute, on masque : un numéro de version à quatre nombres peut y passer.
 *
 * Les répétitions sont bornées : une ligne écrite par un joueur ne doit pas
 * pouvoir faire tourner une expression à l'infini.
 */

export const MASQUE_IP = '[ip masquée]';
export const MASQUE_SECRET = '[masqué]';

const OCTET = '(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)';
const IPV4 = new RegExp(
  `(?<![\\d.])(?:${OCTET}\\.){3}${OCTET}(?!\\.?\\d)`,
  'g',
);
/** Candidats seulement : `isIPv6` tranche (une heure « 12:30:45 » n'en est pas une). */
const IPV6 = /(?<![\w:])[0-9a-f:]{3,39}(?![\w:])/gi;

/** Texte remplacé après la partie gardée ($1). */
const SECRETS: readonly RegExp[] = [
  // /login <mot de passe>, /authme:register <…> <…> ; derrière une autre
  // commande dans « X issued server command: /sudo Toto login <mot de passe> »
  /((?:\/|issued server command: .{0,300}?\s)(?:\w{1,32}:)?(?:login|register|unregister|changepassword)\s{1,3})\S.*/gi,
  // password=…, "game-secret": "…", token: …
  /((?:password|passwd|pwd|mot[ _-]de[ _-]passe|token|jeton|secret|api[-_]?key)\w{0,20}["']?(?:\s{0,3}=|:)\s{0,3})(?:"[^"]{0,300}"|'[^']{0,300}'|[^\s,;]+)/gi,
  // Authorization: Bearer …
  /(\bBearer\s{1,3})[\w.~+/-]{8,}=*/gi,
  // Authorization: Basic … ; « basic settings » n'en est pas un
  /(\b(?:[Bb]asic|BASIC)\s{1,3})(?=[\w+/]{0,200}[A-Z0-9=])[\w+/]{8,}=*/g,
  // Jeton de jeu et JWT : « eyJ… » est le début de tout objet JSON en base64.
  // Au début d'un mot seulement, tiret compris : « -eyJ-eyJ… » reste rapide.
  /(?<![\w-])()eyJ[\w-]{10,}\.[\w-]{10,}(?:\.[\w-]+)?/g,
  // Jeton de bot Discord, webhook Discord
  /(\b)[\w-]{24,28}\.[\w-]{6}\.[\w-]{27,}/g,
  /(discord(?:app)?\.com\/api\/(?:v\d{1,2}\/)?webhooks\/)\S+/gi,
  // Mot de passe dans une adresse : mysql://compte:mdp@hôte
  /(:\/\/[^\s:/@]{1,64}:)[^\s@/]{1,200}(?=@)/g,
];

export function masquer(texte: string): string {
  let propre = texte;
  for (const motif of SECRETS) {
    propre = propre.replace(motif, `$1${MASQUE_SECRET}`);
  }
  return propre.replace(IPV4, MASQUE_IP).replace(IPV6, (m) => {
    if (m !== '::' && isIPv6(m)) return MASQUE_IP;
    // « 2001:db8::1: message » : le dernier deux-points n'est pas à l'adresse.
    return m.endsWith(':') && isIPv6(m.slice(0, -1)) ? `${MASQUE_IP}:` : m;
  });
}

/** « sudo Toto login azerty » : un mot de passe derrière une autre commande. */
const LOGIN_IMBRIQUE =
  /((?:^|\s)(?:\w{1,32}:)?(?:login|register|unregister|changepassword)\s{1,3})\S.*/i;

/** Une commande arrive sans barre oblique : « login » y suit le début ou un espace. */
export function masquerCommande(commande: string): string {
  return masquer(commande.replace(LOGIN_IMBRIQUE, `$1${MASQUE_SECRET}`));
}
