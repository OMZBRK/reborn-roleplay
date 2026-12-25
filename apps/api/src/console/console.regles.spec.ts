import { Role } from '@prisma/client';
import { aCapacite } from '../auth/capacites';
import {
  COMMANDE_LONGUEUR_MAX,
  RESERVEES,
  SENSIBLES,
  commandesProposees,
  jugerCommande,
  normaliserCommande,
  voitServeur,
} from './console.regles';

const NBSP = '\u00a0';

/** Issue courte d'une commande : `oui`, `confirmer`, `refusee` ou `invalide`. */
function juger(role: Role, serveur: string, brut: string): string {
  const j = jugerCommande(role, serveur, brut);
  if (!j.ok) return j.motif;
  return j.confirmation ? 'confirmer' : 'oui';
}

describe('normaliserCommande', () => {
  it.each([
    ['list', 'list', ['list']],
    ['/list', 'list', ['list']],
    ['/  OP x', 'op x', ['op', 'x']],
    ['  // Op  X ', 'op  X', ['op', 'x']],
    [`${NBSP}/${NBSP}op${NBSP}x`, 'op x', ['op', 'x']],
    ['\u3000op\u2003x', 'op x', ['op', 'x']],
    ['minecraft:OP Omar', 'minecraft:op Omar', ['op', 'omar']],
    ['a:b:Stop', 'a:b:stop', ['stop']],
    ['Whitelist   OFF', 'whitelist   OFF', ['whitelist', 'off']],
    ['say Énoncé : 3 €', 'say Énoncé : 3 €', ['say', 'énoncé', ':', '3', '€']],
    ['état', 'état', ['état']],
  ])('%j → %j', (brut, commande, mots) => {
    expect(normaliserCommande(brut)).toEqual({ commande, mots });
  });

  it.each([
    ['vide', ''],
    ['espaces et barres', ' / / '],
    ['retour à la ligne', 'list\nop x'],
    ['retour chariot final', 'list\r'],
    ['tabulation', 'op\tx'],
    ['séparateur de ligne Unicode', 'list\u2028op x'],
    ['caractère nul', 'op\u0000'],
    ['espace sans largeur', 'o\u200bp x'],
    ['sens de lecture inversé', 'say \u202eabc'],
    ['moitié de caractère', 'say \ud83d'],
    ['préfixe sans nom', 'minecraft: op x'],
    ['nom avec barre après le préfixe', 'minecraft:/op x'],
    ['nom entre guillemets', '"op" x'],
    ['trop longue', `say ${'a'.repeat(COMMANDE_LONGUEUR_MAX)}`],
  ])('refuse : %s', (_cas, brut) => {
    expect(typeof normaliserCommande(brut)).toBe('string');
  });

  it('256 caractères tout juste : accepté, barre oblique non comptée', () => {
    const juste = `say ${'a'.repeat(COMMANDE_LONGUEUR_MAX - 4)}`;
    expect(normaliserCommande(`/${juste}`)).toMatchObject({ commande: juste });
  });
});

describe('voitServeur', () => {
  const table: Array<[Role, string[]]> = [
    [Role.OWNER, ['dev', 'build', 'prod', 'autre']],
    [Role.ADMIN, ['dev', 'build', 'prod', 'autre']],
    [Role.RESPONSABLE, ['dev', 'prod']],
    [Role.MODERATOR, ['dev', 'prod']],
    [Role.DEVELOPPEUR, ['dev']],
    [Role.BUILDER, ['build']],
  ];
  const attendu = new Map(table);

  it.each(Object.values(Role))('%s : serveurs de la fiche', (role) => {
    expect(
      ['dev', 'build', 'prod', 'autre'].filter((s) => voitServeur(role, s)),
    ).toEqual(attendu.get(role) ?? []);
  });

  it('un grade a une règle si et seulement s’il a les capacités de la console', () => {
    for (const role of Object.values(Role)) {
      expect(aCapacite(role, 'console.voir')).toBe(attendu.has(role));
      expect(aCapacite(role, 'console.executer')).toBe(attendu.has(role));
    }
  });
});

describe('jugerCommande — listes d’autorisation', () => {
  const MODERATION = ['list', 'say', 'kick', 'tell', 'tps', 'mspt', 'ping'];
  const PAR_GRADE: Array<[Role, string, string[]]> = [
    [Role.RESPONSABLE, 'prod', MODERATION],
    [Role.MODERATOR, 'dev', MODERATION],
    [
      Role.DEVELOPPEUR,
      'dev',
      [
        ...MODERATION,
        ...['spark', 'version', 'plugins', 'combat', 'nexo'],
        ...['sa reload', 'sc reload', 'ms reload', 'creator reload'],
      ],
    ],
    [
      Role.BUILDER,
      'build',
      [
        ...['list', 'say', 'tps', 'time', 'weather', 'gamerule', 'difficulty'],
        ...['mv list', 'mv info', 'mv tp', 'mv create', 'mv import'],
        ...['mv load', 'mv unload', 'mv modify', 'mv gamerule', 'mv setspawn'],
        ...['mv clone', 'mv regen', 'mv remove', 'mv delete', 'mv confirm'],
        ...['chunky', 'tp', 'gamemode'],
      ],
    ],
  ];

  it.each(PAR_GRADE)('%s sur %s : sa liste passe', (role, serveur, liste) => {
    for (const c of liste) {
      expect([c, juger(role, serveur, `${c} x`)]).toEqual([
        c,
        SENSIBLES.includes(c) ? 'confirmer' : 'oui',
      ]);
    }
  });

  it.each(PAR_GRADE)(
    '%s sur %s : tout le reste est refusé, réservées comprises',
    (role, serveur, liste) => {
      const autres = [
        ...RESERVEES,
        ...PAR_GRADE.flatMap(([, , l]) => l).filter((c) => !liste.includes(c)),
        ...['ban x', 'kill x', 'give x', 'data get', 'inconnue', 'list2'],
        ...['minecraft:op x', '/  OP x', 'Execute as @a run op x'],
        ...[`op${NBSP}x`, 'lis', 'kickall', 'sa', 'sc', 'mv', 'mv debug'],
      ];
      for (const c of autres) {
        // `nexo` couvre « nexo reload » : la liste raisonne par premiers mots.
        expect([c, juger(role, serveur, c)]).toEqual([c, 'refusee']);
      }
    },
  );

  it('le préfixe de plugin et la casse ne changent rien à une commande permise', () => {
    expect(juger(Role.MODERATOR, 'dev', '/Minecraft:KICK Omar')).toBe('oui');
    expect(juger(Role.DEVELOPPEUR, 'dev', 'SA Reload')).toBe('oui');
  });

  // `mv dumps` et leurs semblables envoient le journal brut et les réglages du
  // serveur sur un site public.
  it('aucun grade à liste ne publie les journaux, même quand la commande est à lui', () => {
    for (const c of [
      'mv dumps',
      'mv dumps --upload pastesdev --logs append',
      'multiverse-core:MV  Dumps',
      'nexo dumplog',
      'nexo:nexo DUMPLOG',
      'spark heapdump',
      'spark:spark heapdump --compress gzip',
      'essentials dump all',
    ]) {
      for (const [role, serveur] of PAR_GRADE) {
        expect([c, juger(role, serveur, c)]).toEqual([c, 'refusee']);
      }
    }
    expect(juger(Role.DEVELOPPEUR, 'dev', 'nexo reload all')).toBe('oui');
    expect(juger(Role.DEVELOPPEUR, 'dev', 'spark tps')).toBe('oui');
  });

  it('un rechargement permis n’ouvre pas les autres sous-commandes', () => {
    expect(juger(Role.DEVELOPPEUR, 'dev', 'sa learn Omar x')).toBe('refusee');
    expect(juger(Role.DEVELOPPEUR, 'dev', 'sc itemgive x')).toBe('refusee');
  });

  it('un serveur hors de son grade : tout est refusé', () => {
    expect(juger(Role.BUILDER, 'dev', 'list')).toBe('refusee');
    expect(juger(Role.DEVELOPPEUR, 'prod', 'list')).toBe('refusee');
    expect(juger(Role.MODERATOR, 'build', 'list')).toBe('refusee');
    expect(juger(Role.HELPER, 'dev', 'list')).toBe('refusee');
    expect(juger(Role.PLAYER, 'dev', 'list')).toBe('refusee');
  });

  it('le refus dit quoi faire, sans code de grade', () => {
    const j = jugerCommande(Role.BUILDER, 'build', 'stop');
    expect(j).toMatchObject({ ok: false, commande: 'stop' });
    expect(!j.ok && j.message).toContain('Commandes permises : list, say');
  });
});

describe('jugerCommande — réservées et sensibles', () => {
  it.each([
    'op x',
    'minecraft:op x',
    '/  OP x',
    `/${NBSP}Op${NBSP}x`,
    'deop x',
    'stop',
    'restart',
    'spigot:restart',
    'reload confirm',
    'bukkit:rl',
    'Execute as @a run say x',
    'function a:b',
    'return run op x',
    'schedule function a:b 1t',
    'sudo x',
    'lp user x parent set owner',
    'luckperms:lp editor',
    'perms user x',
    'whitelist off',
    'Whitelist   OFF',
    'minecraft:whitelist off',
    'ban-ip 1',
    'pardon-ip 1',
    'plugman load x',
    'save-off',
    // Les mêmes commandes sous leurs noms EssentialsX.
    'esudo Omar op x',
    'essentials:ESUDO * op x',
    'banip 1',
    'ebanip 1',
    'tempbanip 1 1d',
    'etempbanip 1 1d',
    'unbanip 1',
    'eunbanip 1',
    'pardonip 1',
    'epardonip 1',
    // Ce qui publie le journal, ou écrit la mémoire du serveur sur son disque.
    'mv dumps',
    'nexo dumplog',
    'essentials dump',
    'eessentials dump',
    'ess dump all',
    'eess dump',
    'essversion dump',
    'spark heapdump',
    'paper heap',
  ])('%j : refusée à l’administrateur, permise au propriétaire', (c) => {
    expect(juger(Role.ADMIN, 'dev', c)).toBe('refusee');
    expect(juger(Role.OWNER, 'dev', c)).not.toBe('refusee');
  });

  it.each([
    'whitelist on',
    'whitelist add x',
    'save-all',
    'save-on',
    'pardon x',
    'say op stop execute',
    'opale',
    'mv list',
    'tp @s 0 0 0',
    'say contact@exemple',
    'say 2*3 = 6',
    'tell @p[distance=..5] bonjour',
    'tell @r bonjour',
    'essentials reload',
    'commande-inconnue x',
  ])('%j : libre pour l’administrateur, sans confirmation', (c) => {
    expect(juger(Role.ADMIN, 'build', c)).toBe('oui');
  });

  it.each([
    'kill x',
    'minecraft:kill',
    'ban x',
    'clear x',
    'mv delete monde',
    'MV  Remove monde',
    'mvdelete monde',
    'mv regen monde',
    'kick @a',
    'kick @A[distance=..5] dehors',
    'tp @e[type=cow] 0 0 0',
    'give @a stone',
    // Autres noms des mêmes effets.
    'kickall Maintenance',
    'essentials:ekickall',
    'eban x',
    'tempban x 1d',
    'etempban x 1d',
    'ekill x',
    'killall all',
    'mobkill all',
    'butcher',
    'remove all',
    'eremove drops',
    'nuke',
    'ci x',
    'eci x',
    'clearinventory x',
    'eclear *',
    'tpall',
    'etpall x',
    'purpur reload',
    'paper reload',
    'spigot reload',
    // Tout le monde, sans écrire `@a`.
    'give @r[limit=99] stone',
    'tp @p[distance=..500, limit = 50] 0 0 0',
    'give @n[type=player,"limit"=99] stone',
    'eco give * 100',
    'heal **',
  ])('%j : à confirmer, administrateur et propriétaire', (c) => {
    expect(juger(Role.ADMIN, 'build', c)).toBe('confirmer');
    expect(juger(Role.OWNER, 'build', c)).toBe('confirmer');
  });

  it('stop, restart et reload : à confirmer aussi pour le propriétaire', () => {
    for (const c of ['stop', 'restart', 'reload', '/minecraft:reload']) {
      expect(juger(Role.OWNER, 'prod', c)).toBe('confirmer');
    }
  });

  it('une commande sensible permise par une liste se confirme aussi', () => {
    expect(juger(Role.MODERATOR, 'dev', 'kick @a maintenance')).toBe(
      'confirmer',
    );
    expect(juger(Role.BUILDER, 'build', 'mv delete monde')).toBe('confirmer');
  });

  it('les listes sont en minuscules, un ou deux mots', () => {
    for (const c of [...RESERVEES, ...SENSIBLES]) {
      expect(c).toMatch(/^[a-z-]+( [a-z]+)?$/);
    }
  });
});

// Mêmes essais que ReglesCommandeTest.java (plugin RebornConsole).
describe('jugerCommande — une commande cachée dans une autre', () => {
  it.each([
    'summon minecraft:command_block_minecart ~ ~ ~ {Command:"lp editor"}',
    'setblock 0 64 0 minecraft:chain_command_block{Command:"lp editor"}',
    'setblock 0 64 0 REPEATING_COMMAND_BLOCK',
    'give Eve command_block',
    'summon falling_block ~ ~ ~ {BlockState:{Name:"minecraft:command\\x5fblock"}}',
    'summon falling_block ~ ~ ~ {BlockState:{Name:"minecraft:\\u0063ommand_bloc"}}',
    'data merge block 0 64 0 {Command:"lp editor"}',
    'data modify block 0 64 0 Command set value "lp editor"',
    'gamerule command_blocks_work true',
    'gamerule commandBlocksEnabled true',
    'tellraw @p {text:"ici",click_event:{action:"run_command",command:"/lp editor"}}',
    'tellraw @p {"text":"ici","clickEvent":{"action":"open_url"}}',
    'dialog show @p {type:"notice",action:{action:{type:"run_command"}}}',
    'debug function a:b',
    'minecraft:debug FUNCTION a:b',
    'cast forcecast Eve sort',
    'c Eve',
    'ms cast as Eve sort',
    'magicspells:ms CAST Eve sort',
    'magicspells cast self sort',
    'mm test cast sort',
    'mythicmobs cast sort',
  ])('%j : refusée à l’administrateur, permise au propriétaire', (c) => {
    expect(juger(Role.ADMIN, 'prod', c)).toBe('refusee');
    expect(juger(Role.OWNER, 'prod', c)).toBe('oui');
  });

  it.each([
    'say un command_block est posé',
    'tell Toto run_command',
    'minecraft:say command: oui',
    'tellraw @p "ligne\\nsuivante"',
    'tellraw @p {text:"bonjour"}',
    'setblock 0 64 0 stone',
    'summon cow ~ ~ ~',
    'data get entity Toto',
    'debug start',
    'ms reload',
    'mm reload',
    'gamerule keepInventory true',
    'commande x',
  ])('%j : toujours permise à l’administrateur', (c) => {
    expect(juger(Role.ADMIN, 'dev', c)).toBe('oui');
  });

  it('les grades à liste non plus : le builder n’allume pas les blocs de commande', () => {
    expect(
      juger(Role.BUILDER, 'build', 'gamerule command_blocks_work true'),
    ).toBe('refusee');
    expect(juger(Role.BUILDER, 'build', 'gamerule keepInventory true')).toBe(
      'oui',
    );
  });
});

describe('commandesProposees', () => {
  it('chaque commande proposée a une phrase et est vraiment permise', () => {
    for (const role of Object.values(Role)) {
      for (const serveur of ['dev', 'build', 'prod']) {
        for (const c of commandesProposees(role, serveur)) {
          expect([c.commande, c.aide]).not.toEqual([c.commande, '']);
          expect(juger(role, serveur, c.commande)).toBe(
            SENSIBLES.includes(c.commande) ? 'confirmer' : 'oui',
          );
        }
      }
    }
  });

  it('builder : sa liste ; administrateur : celles des grades du serveur, sans doublon', () => {
    const noms = (role: Role, serveur: string) =>
      commandesProposees(role, serveur).map((c) => c.commande);
    expect(noms(Role.BUILDER, 'build')).toContain('mv create');
    expect(noms(Role.BUILDER, 'build')).not.toContain('mv');
    expect(noms(Role.ADMIN, 'build')).toEqual(noms(Role.BUILDER, 'build'));
    const dev = noms(Role.OWNER, 'dev');
    expect(dev).toEqual(expect.arrayContaining(['kick', 'sa reload', 'nexo']));
    expect(new Set(dev).size).toBe(dev.length);
    expect(noms(Role.BUILDER, 'dev')).toEqual([]);
    expect(noms(Role.HELPER, 'dev')).toEqual([]);
  });
});
