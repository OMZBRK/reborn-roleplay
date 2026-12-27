import type { GradeEquipe, Role } from '@/lib/types';

/**
 * Les accès d'un grade mis en phrases, groupés et comparés (PANEL_V3 §5). La
 * liste et les libellés viennent de l'API (GET /admin/grades) : rien ici
 * n'ouvre un droit.
 */

/** Le métier de chaque grade, en une phrase. */
export const METIER_GRADES: Record<Role, string> = {
  PLAYER: 'Doit passer sa candidature pour jouer.',
  WHITELISTED: 'Joue sur le serveur, sans accès au panel.',
  TESTEUR: 'Essaie les nouveautés et signale les bugs.',
  BUILDER: 'Construit les décors sur le serveur build.',
  GRAPHISTE: 'Dessine les textures et les visuels du jeu.',
  SCENARISTE: 'Écrit l’univers et tient le wiki à jour.',
  COMMUNITY_MANAGER: 'Fait vivre le Discord et publie les annonces.',
  ANIMATEUR: 'Prépare et anime les scènes en jeu.',
  GAME_DESIGNER: 'Conçoit et équilibre le jeu.',
  HELPER: 'Accueille les joueurs et répond aux tickets.',
  MODELISATEUR: 'Crée les modèles 3D et les emotes.',
  DEVELOPPEUR: 'Programme le jeu.',
  WHITELIST_REVIEWER: 'Relit les candidatures et tient la douane.',
  MODERATOR: 'Fait respecter les règles et pose les sanctions.',
  RESPONSABLE: 'Encadre un pôle et suit le travail de l’équipe.',
  ADMIN: 'Gère le serveur, la sécurité et les grades.',
  OWNER: 'Dirige le serveur, avec tous les accès.',
};

const THEMES = [
  { code: 'joueurs', label: 'Joueurs', prefixes: ['joueurs', 'candidatures', 'douane'] },
  { code: 'moderation', label: 'Modération', prefixes: ['tickets', 'prises', 'sanctions', 'securite', 'audit'] },
  { code: 'serveur', label: 'Serveur', prefixes: ['console', 'creatures', 'carte', 'meteo', 'lumieres', 'fichiers', 'publications'] },
  { code: 'contenu', label: 'Contenu', prefixes: ['wiki', 'transferts', 'discord', 'reponses-types'] },
  { code: 'equipe', label: 'Équipe', prefixes: ['panel', 'equipe', 'grades', 'pilotage'] },
  // Une capacité ajoutée à l'API sans thème ici reste visible.
  { code: 'autres', label: 'Autres', prefixes: [] },
] as const;

type Theme = (typeof THEMES)[number]['code'];

export interface Acces {
  code: string;
  theme: Theme;
  texte: string;
}

/**
 * La capacité « console » est la même pour tous ; les serveurs et les commandes
 * dépendent du grade (PANEL_V3 §6.3, console.regles.ts de l'API).
 */
const CONSOLE: Partial<Record<Role, { code: string; texte: string }>> = {
  BUILDER: { code: 'console.build', texte: 'Console du serveur build, commandes de construction' },
  DEVELOPPEUR: { code: 'console.dev', texte: 'Console du serveur dev, commandes de développement' },
  MODERATOR: { code: 'console.moderation', texte: 'Console des serveurs dev et prod, commandes de modération' },
  RESPONSABLE: { code: 'console.moderation', texte: 'Console des serveurs dev et prod, commandes de modération' },
  ADMIN: { code: 'console.tous', texte: 'Console de tous les serveurs, sauf les commandes réservées au propriétaire' },
  OWNER: { code: 'console.toutes', texte: 'Console de tous les serveurs, toutes les commandes' },
};

/** Un accès en couvre d'autres : « tous les tickets » vaut « tickets Bug ». */
function couvert(code: string, par: string): boolean {
  if (code === par) return true;
  switch (par) {
    case 'tickets.traiter':
      return code === 'tickets.bug';
    case 'discord.publier':
      return code === 'discord.build';
    case 'pilotage.analyses':
      return code === 'pilotage.voir';
    case 'console.tous':
      return code.startsWith('console.') && code !== 'console.toutes';
    case 'console.toutes':
      return code.startsWith('console.');
    case 'fichiers.racine':
      return code.startsWith('fichiers.') && code !== 'fichiers.ecrire';
    case 'fichiers.plugins':
      return code.startsWith('fichiers.') && code !== 'fichiers.ecrire' && code !== 'fichiers.racine';
    default:
      return false;
  }
}

const possede = (acces: Acces[], code: string) => acces.some((a) => couvert(code, a.code));
const rangTheme = (t: Theme) => THEMES.findIndex((x) => x.code === t);

/** Tous les accès d'un grade, un par capacité, dans l'ordre des thèmes. */
export function accesDe(grade: GradeEquipe | undefined): Acces[] {
  const liste: Acces[] = [];
  for (const c of grade?.capacites ?? []) {
    const prefixe = c.code.split('.')[0]!;
    const theme = THEMES.find((t) => (t.prefixes as readonly string[]).includes(prefixe))?.code ?? 'autres';
    const portee = prefixe === 'console' ? CONSOLE[grade!.code] : undefined;
    const acces = { code: portee?.code ?? c.code, texte: portee?.texte ?? c.libelle, theme };
    if (!liste.some((a) => a.code === acces.code)) liste.push(acces);
  }
  return liste.sort((a, b) => rangTheme(a.theme) - rangTheme(b.theme));
}

/** Retire ce qu'un accès plus large dit déjà et réunit les dossiers de fichiers en une phrase. */
export function resumer(acces: Acces[]): Acces[] {
  const utiles = acces.filter((a) => !acces.some((b) => b !== a && couvert(a.code, b.code)));
  const dossiers = utiles.filter((a) => a.code.startsWith('fichiers.') && a.texte.includes(' : '));
  if (dossiers.length < 2) return utiles;
  const [intitule] = dossiers[0]!.texte.split(' : ');
  const noms = dossiers.map((d) => d.texte.split(' : ')[1]!.replace(/ \(.*\)$/, ''));
  return utiles
    .filter((a) => a === dossiers[0] || !dossiers.includes(a))
    .map((a) => (a === dossiers[0] ? { ...a, texte: `${intitule} : ${noms.join(', ')}` } : a));
}

/** Ce que l'on gagne et ce que l'on perd en passant d'un grade à l'autre. */
export function comparer(avant: GradeEquipe | undefined, apres: GradeEquipe | undefined) {
  const a = accesDe(avant);
  const b = accesDe(apres);
  return {
    ouvre: resumer(b.filter((x) => !possede(a, x.code))),
    ferme: resumer(a.filter((x) => !possede(b, x.code))),
  };
}

/** Accès rangés par thème, sans « se connecter au panel » (toute l'équipe l'a). */
export function parTheme<T extends Acces>(acces: T[]): Array<{ code: Theme; label: string; acces: T[] }> {
  return THEMES.map((t) => ({
    code: t.code,
    label: t.label,
    acces: acces.filter((a) => a.theme === t.code && a.code !== 'panel.acceder'),
  })).filter((t) => t.acces.length > 0);
}

/** Lignes du tableau « Comparer deux grades ». */
export function lignesComparees(a: GradeEquipe | undefined, b: GradeEquipe | undefined) {
  const deA = accesDe(a);
  const deB = accesDe(b);
  const tous = [...deA, ...deB.filter((x) => !deA.some((y) => y.code === x.code))];
  return tous.map((x) => ({ ...x, a: possede(deA, x.code), b: possede(deB, x.code) }));
}
