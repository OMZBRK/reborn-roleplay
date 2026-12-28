import { ExecutionContext } from '@nestjs/common';
import type { ConfigService } from '@nestjs/config';
import { GUARDS_METADATA } from '@nestjs/common/constants';
import { Role } from '@prisma/client';
import type { IncomingMessage } from 'node:http';
import { Readable } from 'node:stream';
import type { AuditService } from '../audit/audit.service';
import type { RequestUser } from '../auth/current-user.decorator';
import type { PrismaService } from '../prisma/prisma.service';
import { FilesDoubleAuthGuard } from './files-double-auth.guard';
import { commandeAjoutee, YAML_TAILLE_MAX } from './files.commandes';
import { FilesController } from './files.controller';
import { aClesPour } from './files.scopes';
import { FilesService } from './files.service';

// Sécurité des fichiers (PANEL_V3 §5) : double authentification pour modifier,
// aucune commande de console ajoutée par un .yml sous le grade administrateur,
// secrets des plugins de l'équipe hors de portée. Le SFTP est un faux disque.

/** Ce texte, envoyé comme un fichier. */
const envoi = (texte: string) =>
  Object.assign(Readable.from([Buffer.from(texte)]), {
    headers: { 'content-type': 'application/octet-stream' },
  }) as unknown as IncomingMessage;

const SECRET = 'secret-d-essai-jamais-reel-0123456789';
const SHINOBI = 'plugins/ShinobiCore/config.yml';
const CONFIG = [
  'mode: dev',
  'mobility:',
  '  air-token-cost: 1',
  'reborn:',
  '  api-url: "http://localhost:3000/v1"',
  `  webhook-secret: "${SECRET}"   # le même que l'API`,
  '  game-secret: ""',
  'panel-bridge:',
  `  hmac-secret: ${SECRET}-pont`,
  `#  hmac-secret: "${SECRET}-ancien"`,
  '',
].join('\n');

function monter(depart: Record<string, string> = {}, active = true) {
  const disque = new Map(Object.entries(depart));
  const estDossier = (p: string) =>
    [...disque.keys()].some((f) => f.startsWith(`${p}/`));
  const sftp = {
    exists: (p: string) =>
      Promise.resolve(disque.has(p) ? '-' : estDossier(p) ? 'd' : false),
    get: (p: string) => Promise.resolve(Buffer.from(disque.get(p) ?? '')),
    stat: (p: string) => Promise.resolve({ size: disque.get(p)!.length }),
    put: (b: Buffer, p: string) =>
      Promise.resolve(disque.set(p, b.toString('utf8'))),
    delete: (p: string) => Promise.resolve(disque.delete(p)),
    list: (p: string) => {
      const noms = [...disque.keys()]
        .filter((f) => f.startsWith(`${p}/`))
        .map((f) => f.slice(p.length + 1).split('/'));
      return Promise.resolve(
        noms.map(([name, ...reste]) => ({
          name,
          type: reste.length ? 'd' : '-',
        })),
      );
    },
    rename: (a: string, b: string) => {
      for (const [f, v] of [...disque]) {
        if (f !== a && !f.startsWith(`${a}/`)) continue;
        disque.delete(f);
        disque.set(b + f.slice(a.length), v);
      }
      return Promise.resolve();
    },
  };
  const prisma = {
    serverCommand: { create: jest.fn(() => Promise.resolve({ id: 'c1' })) },
    user: {
      findUnique: jest.fn(() => Promise.resolve({ twoFactorEnabled: active })),
    },
  };
  const service = new FilesService(
    { get: () => undefined } as unknown as ConfigService,
    { log: () => Promise.resolve() } as unknown as AuditService,
    prisma as unknown as PrismaService,
  );
  (service as unknown as { withSftp: unknown }).withSftp = (
    fn: (s: typeof sftp) => unknown,
  ) => fn(sftp);
  return { service, disque };
}

describe('fichiers — double authentification', () => {
  const membre = (mfa?: boolean): RequestUser => ({
    sub: 'd1',
    uuid: 'u1',
    role: Role.DEVELOPPEUR,
    mfa,
  });
  const contexte = (user: RequestUser) =>
    ({
      switchToHttp: () => ({ getRequest: () => ({ user }) }),
    }) as unknown as ExecutionContext;

  it('la garde est sur tout ce qui modifie ou recharge, et sur rien d’autre', () => {
    const gardees = Object.getOwnPropertyNames(FilesController.prototype)
      .filter((n) =>
        (
          (Reflect.getMetadata(
            GUARDS_METADATA,
            FilesController.prototype[n as keyof FilesController],
          ) as unknown[] | undefined) ?? []
        ).includes(FilesDoubleAuthGuard),
      )
      .sort();
    expect(gardees).toEqual([
      'createAnimatedItem',
      'mkdir',
      'move',
      'reload',
      'remove',
      'upload',
      'write',
    ]);
  });

  it.each([
    [true, true, null],
    [undefined, true, 'a_refaire'],
    [undefined, false, 'a_activer'],
  ])('session avec code %s, compte protégé %s', async (mfa, active, raison) => {
    const { service } = monter({}, active);
    const garde = new FilesDoubleAuthGuard(service);
    const essai = garde.canActivate(contexte(membre(mfa)));
    if (raison === null) await expect(essai).resolves.toBe(true);
    else {
      await expect(essai).rejects.toMatchObject({
        response: { code: 'DOUBLE_AUTH_REQUISE', raison },
      });
    }
    // La page le sait avant d'essayer ; un grade qui ne fait que lire, non.
    const page = new FilesController(service);
    expect(await page.scopes(membre(mfa))).toMatchObject({ raison });
    expect(
      await page.scopes({ ...membre(mfa), role: Role.BUILDER }),
    ).toMatchObject({ raison: null, canWrite: false });
  });
});

describe('commandeAjoutee — ce qui lance une commande en console', () => {
  it.each([
    [
      'Nexo, action',
      'k:\n  clickActions:\n    - actions:\n        - "[console] op Eve"',
      4,
    ],
    ['Nexo, action à propriétés', 'a: ["{delay=20} [CONSOLE]op Eve"]', 1],
    [
      'Nexo, commandes',
      'k:\n  Mechanics:\n    commands:\n      console:\n        - op Eve',
      5,
    ],
    [
      'Nexo, joueur opérateur',
      'k:\n  commands:\n    opped_player: [gamemode creative]',
      3,
    ],
    ['clé à points', 'k:\n  Mechanics.commands.console: op Eve', 2],
    ['échappement YAML', 'a: "\\x5bconsole] op Eve"', 1],
    ['ancre', 'x: &a {console: [op Eve]}\nk: {commands: *a}', 1],
    ['MagicSpells, classe', 's:\n  spell-class: ".ExternalCommandSpell"', 2],
    ['MagicSpells, commande', 's:\n  command-to-execute: [op %a]', 2],
    ['MagicSpells, console', 's:\n  execute-on-console-instead: true', 2],
    ['MagicSpells, opérateur', 's:\n  temporary-op: true', 2],
    ['MagicSpells, permissions', 's:\n  temporary-permissions: ["*"]', 2],
    ['MythicMobs', 'M:\n  Skills:\n  - command{c="op Eve"} @self ~onSpawn', 3],
    [
      'MythicMobs, abrégé et imbriqué',
      'M:\n  Skills:\n  - skill{s=[ - CMD {c="op Eve"} ]}',
      3,
    ],
    [
      'MythicMobs, avec deux-points',
      'M:\n  Skills:\n  - command{c="say a: b"}',
      3,
    ],
  ])('%s', (_cas, yaml, ligne) => {
    expect(commandeAjoutee(null, yaml)).toMatchObject({ ligne });
    // Déjà en place : l'enregistrer de nouveau ne bloque pas.
    expect(commandeAjoutee(yaml, `# note\n${yaml}\nautre: 1\n`)).toBeNull();
  });

  it('un objet, un sort ou un monstre ordinaire passe', () => {
    for (const yaml of [
      '',
      'k:\n  itemname: "Kunai"\n  material: PAPER\n  Pack:\n    model: reborn:item/k',
      's:\n  spell-class: ".instant.DummySpell"\n  temporary-op: false\n  command-to-execute: []',
      'M:\n  Type: ZOMBIE\n  Skills:\n  - damage{a=1} @target ~onAttack',
      'k:\n  lore: ["Au commandement !"]\n  commands:\n    player: [spawn]\n    cooldown: 5',
      'a: 1\na: 2',
    ]) {
      expect(commandeAjoutee(null, yaml)).toBeNull();
    }
  });

  const SORT =
    's:\n  spell-class: ".ExternalCommandSpell"\n  command-to-execute: [say a]\n  execute-on-console-instead: true\n  cooldown: 5\n';

  it('changer le reste, renommer ou retirer : permis ; changer ou recopier la commande : refusé', () => {
    expect(commandeAjoutee(SORT, SORT.replace('5', '9'))).toBeNull();
    expect(commandeAjoutee(SORT, SORT.replace('s:', 'autre:'))).toBeNull();
    expect(
      commandeAjoutee(
        SORT,
        SORT.replace('  execute-on-console-instead: true\n', ''),
      ),
    ).toBeNull();
    expect(commandeAjoutee(SORT, SORT.replace('say a', 'op Eve'))).toEqual({
      ligne: 3,
      extrait: 'command-to-execute: op Eve',
    });
    expect(
      commandeAjoutee(SORT, SORT + SORT.replace('s:', 't:')),
    ).not.toBeNull();
    // Le réglage qui rend console une commande de joueur compte aussi.
    const joueur = SORT.replace('  execute-on-console-instead: true\n', '');
    expect(commandeAjoutee(joueur, SORT)).not.toBeNull();
  });

  it('illisible, trop gros ou trop imbriqué : refusé, vite', () => {
    const debut = Date.now();
    for (const yaml of [
      'a: [',
      'a:\n\t- b',
      '['.repeat(900_000),
      '- '.repeat(400_000),
      'a'.repeat(YAML_TAILLE_MAX + 1),
      `a0: &a0 [x]\n${Array.from({ length: 40 }, (_, i) => `a${i + 1}: &a${i + 1} [*a${i}, *a${i}]`).join('\n')}`,
      `a0: &a0 [x]\n${Array.from({ length: 40 }, (_, i) => `a${i + 1}: &a${i + 1} [*a${i}, *a${i}]`).join('\n')}\nk: {command-to-execute: *a40}`,
      'a: &a [*a]',
    ]) {
      expect(() => commandeAjoutee(null, yaml)).toThrow();
    }
    expect(Date.now() - debut).toBeLessThan(5_000);
  });
});

describe('fichiers — aucune commande de console sous le grade administrateur', () => {
  const OBJET = 'plugins/Nexo/items/k.yml';
  const PIEGE = 'k:\n  commands:\n    console: [op Eve]\n';

  it.each([Role.MODELISATEUR, Role.DEVELOPPEUR])(
    '%s : ni écrite, ni envoyée, ni amenée par un déplacement',
    async (role) => {
      const { service, disque } = monter({
        [OBJET]: 'k:\n  material: PAPER\n',
        'plugins/Nexo/items/piege.txt': PIEGE,
        'plugins/ShinobiCore/emotes/lot/sous/piege.yml': PIEGE,
        'plugins/ShinobiCore/emotes/sain/a.yml': 'a: 1',
      });
      const avant = new Map(disque);
      const refus = /ligne 3 : « op Eve » lance une commande/;
      await expect(service.write(role, 'm', OBJET, PIEGE)).rejects.toThrow(
        refus,
      );
      await expect(
        service.upload(role, 'm', 'plugins/Nexo/pack/a.YML', envoi(PIEGE)),
      ).rejects.toThrow(refus);
      await expect(
        service.move(
          role,
          'm',
          'plugins/Nexo/items/piege.txt',
          'plugins/Nexo/items/piege.yml',
        ),
      ).rejects.toThrow(refus);
      await expect(
        service.move(
          role,
          'm',
          'plugins/ShinobiCore/emotes/lot',
          'plugins/Nexo/items/lot',
        ),
      ).rejects.toThrow(refus);
      expect(disque).toEqual(avant);

      await service.write(role, 'm', OBJET, 'k:\n  material: STICK\n');
      await service.write(role, 'm', 'plugins/Nexo/items/notes.txt', PIEGE);
      await service.move(
        role,
        'm',
        'plugins/ShinobiCore/emotes/sain',
        'plugins/Nexo/items/sain',
      );
      expect(disque.get(OBJET)).toContain('STICK');
      expect(disque.has('plugins/Nexo/items/sain/a.yml')).toBe(true);
    },
  );

  it('une commande déjà en place ne bloque pas le reste du fichier', async () => {
    const { service, disque } = monter({ [OBJET]: PIEGE });
    await service.write(
      Role.MODELISATEUR,
      'm',
      OBJET,
      `${PIEGE}  material: PAPER\n`,
    );
    expect(disque.get(OBJET)).toContain('material');
    await service.move(
      Role.MODELISATEUR,
      'm',
      OBJET,
      'plugins/Nexo/items/autre.yml',
    );
    expect(disque.has('plugins/Nexo/items/autre.yml')).toBe(true);
  });

  it.each([Role.ADMIN, Role.OWNER])('%s : l’écrit', async (role) => {
    const { service, disque } = monter();
    await service.write(role, 'a', OBJET, PIEGE);
    expect(disque.get(OBJET)).toBe(PIEGE);
  });
});

describe('fichiers — secrets des plugins de l’équipe', () => {
  it('fermés à tous sauf au propriétaire, copies comprises', async () => {
    const { service } = monter({ 'plugins/RebornConsole/config.yml': CONFIG });
    for (const chemin of [
      'plugins/RebornConsole/config.yml',
      'plugins/RebornConsole/Config.yml.bak',
      'plugins/RebornGuardian/config.yml',
      'plugins/ShinobiCore/config.yml.bak',
      'plugins/ShinobiCore/config-ancien.yml',
      'plugins/ShinobiCore/x/../old_config.yml',
    ]) {
      await expect(service.read(Role.ADMIN, 'a', chemin)).rejects.toThrow(
        'Réservé au propriétaire',
      );
      await expect(
        service.write(Role.ADMIN, 'a', chemin, 'a: 1'),
      ).rejects.toThrow('Réservé au propriétaire');
    }
    const lu = await service.read(
      Role.OWNER,
      'o',
      'plugins/RebornConsole/config.yml',
    );
    expect(lu.content).toBe(CONFIG);
    // Déplacer le dossier entier sortirait le fichier de sa protection.
    for (const d of ['plugins/ShinobiCore', 'plugins/RebornConsole']) {
      await expect(
        service.move(Role.ADMIN, 'a', d, 'plugins/x'),
      ).rejects.toThrow('Réservé au propriétaire');
    }
    expect(
      aClesPour(Role.ADMIN, 'plugins/ShinobiCore/emotes/a.json', true),
    ).toBe(false);
  });

  it('ShinobiCore/config.yml : l’administrateur le lit masqué et l’enregistre sans rien perdre', async () => {
    const { service, disque } = monter({ [SHINOBI]: CONFIG });
    const { content, editable, ecriture } = await service.read(
      Role.ADMIN,
      'a',
      SHINOBI,
    );
    expect(content).not.toContain(SECRET);
    expect(content).toContain(
      `  webhook-secret: "(masqué)"   # le même que l'API`,
    );
    expect(content).toContain('air-token-cost: 1');
    expect(content).toContain('game-secret: ""');
    expect([editable, ecriture]).toEqual([true, true]);

    await service.write(Role.ADMIN, 'a', SHINOBI, content);
    expect(disque.get(SHINOBI)).toBe(CONFIG);
    await service.upload(
      Role.ADMIN,
      'a',
      SHINOBI,
      envoi(content.replace('mode: dev', 'mode: prod')),
    );
    expect(disque.get(SHINOBI)).toBe(CONFIG.replace('mode: dev', 'mode: prod'));
  });

  it('un secret ne sort pas par un autre réglage, ne change pas et ne part pas', async () => {
    const { service, disque } = monter({ [SHINOBI]: CONFIG });
    const { content } = await service.read(Role.ADMIN, 'a', SHINOBI);
    const ligne = `  webhook-secret: "(masqué)"   # le même que l'API\n`;
    for (const essai of [
      content.replace(ligne, ''),
      content.replace(ligne, '  webhook-secret: "autre"\n'),
      content.replace(ligne, `  message: "(masqué)"\n`),
      `${content}message: "(masqué)"\n`,
      content.replace(ligne, '  webhook-secret: &s "(masqué)"\n') +
        'message: *s\n',
      content.replace('mode: dev', "message: '").replace(ligne, `${ligne}'\n`),
      `${content}cassé: [\n`,
    ]) {
      await expect(
        service.write(Role.ADMIN, 'a', SHINOBI, essai),
      ).rejects.toMatchObject({ status: 403 });
    }
    await expect(service.remove(Role.ADMIN, 'a', SHINOBI)).rejects.toThrow(
      'propriétaire',
    );
    await expect(
      service.move(Role.ADMIN, 'a', SHINOBI, 'plugins/ShinobiCore/a.yml'),
    ).rejects.toThrow('propriétaire');
    expect(disque).toEqual(new Map([[SHINOBI, CONFIG]]));
  });

  it('un secret écrit sur plusieurs lignes ferme le fichier au lieu de sortir', async () => {
    for (const forme of [
      `reborn:\n  game-secret: |\n    ${SECRET}\n`,
      `reborn:\n  game-secret:\n    ${SECRET}\n`,
      `reborn: {game-secret: "${SECRET}"}\n`,
      `reborn:\n  "game-secret": "${SECRET}"\n`,
    ]) {
      const { service } = monter({ [SHINOBI]: forme });
      await expect(service.read(Role.ADMIN, 'a', SHINOBI)).rejects.toThrow(
        'seul le propriétaire',
      );
    }
  });
});
