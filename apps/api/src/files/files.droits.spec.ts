import { ForbiddenException } from '@nestjs/common';
import type { ConfigService } from '@nestjs/config';
import { Role } from '@prisma/client';
import type { IncomingMessage } from 'node:http';
import { Readable } from 'node:stream';
import type { AuditService } from '../audit/audit.service';
import type { PrismaService } from '../prisma/prisma.service';
import { RELOAD_TARGETS } from './files.scopes';
import { FilesService } from './files.service';

// Droits de fichiers des grades de l'équipe (PANEL_V3 §5) : le builder lit une
// partie de Nexo et rien d'autre, sans écrire ni recharger ; le graphiste écrit
// dans le pack Nexo et les ressources du créateur ; les clés de Nexo restent aux
// administrateurs. Le SFTP n'est jamais atteint : les refus tombent avant lui.

function monter() {
  const prisma = {
    serverCommand: { create: jest.fn(() => Promise.resolve({ id: 'c1' })) },
  };
  const audit = { log: jest.fn(() => Promise.resolve(undefined)) };
  const service = new FilesService(
    { get: jest.fn() } as unknown as ConfigService,
    audit as unknown as AuditService,
    prisma as unknown as PrismaService,
  );
  const sftp = jest.fn(() => Promise.resolve([]));
  (service as unknown as { withSftp: typeof sftp }).withSftp = sftp;
  return { service, prisma, audit, sftp };
}

/** Un envoi d'un octet. */
function envoi() {
  return Object.assign(Readable.from([Buffer.from('a')]), {
    headers: { 'content-type': 'application/octet-stream' },
  }) as unknown as IncomingMessage;
}

const NEXO = 'plugins/Nexo/items/kunai.yml';
const PACK = 'plugins/Nexo/pack/assets/reborn/textures/item/kunai.png';
const CLES = 'plugins/Nexo/settings.yml';
const CREATEUR = 'plugins/ShinobiCore/creator-assets/tenues/a.png';

describe('fichiers — builder : lecture de Nexo seulement', () => {
  it('voit quatre dossiers de Nexo, sans droit d’écriture ni cible de rechargement', () => {
    const { service } = monter();
    const s = service.scopesFor(Role.BUILDER);
    expect(s.canWrite).toBe(false);
    expect(s.roots.map((r) => [r.path, r.lecture])).toEqual([
      ['plugins/Nexo/pack', true],
      ['plugins/Nexo/items', true],
      ['plugins/Nexo/glyphs', true],
      ['plugins/Nexo/recipes', true],
    ]);
    expect(service.reloadTargetsFor(Role.BUILDER)).toEqual([]);
  });

  it('lit dans Nexo, jamais ailleurs, même par « .. »', async () => {
    const { service, sftp } = monter();
    expect(
      (await service.list(Role.BUILDER, 'plugins/Nexo/items')).ecriture,
    ).toBe(false);
    expect(sftp).toHaveBeenCalledTimes(1);
    for (const chemin of [
      'plugins/Nexo',
      CLES,
      'plugins/Nexo/items/../settings.yml',
      'plugins/ShinobiCore/config.yml',
      'server.properties',
      'plugins/Nexo/../ShinobiCore/config.yml',
      'plugins/Nexo2/a.yml',
    ]) {
      await expect(
        service.read(Role.BUILDER, 'b1', chemin),
      ).rejects.toBeInstanceOf(ForbiddenException);
    }
    expect(sftp).toHaveBeenCalledTimes(1);
  });

  it('n’écrit, ne supprime, ne déplace, ne crée et ne recharge rien', async () => {
    const { service, prisma, audit, sftp } = monter();
    const essais = [
      () => service.write(Role.BUILDER, 'b1', NEXO, 'a: 1'),
      () => service.upload(Role.BUILDER, 'b1', NEXO, envoi()),
      () => service.remove(Role.BUILDER, 'b1', NEXO),
      () => service.mkdir(Role.BUILDER, 'b1', 'plugins/Nexo/nouveau'),
      () => service.move(Role.BUILDER, 'b1', NEXO, 'plugins/Nexo/b.yml'),
      () =>
        service.createAnimatedItem(
          Role.BUILDER,
          'b1',
          { id: 'kunai' },
          envoi(),
        ),
      ...Object.keys(RELOAD_TARGETS).map(
        (cible) => () => service.reload(Role.BUILDER, 'b1', cible),
      ),
    ];
    for (const essai of essais) {
      await expect(essai()).rejects.toBeInstanceOf(ForbiddenException);
    }
    expect(sftp).not.toHaveBeenCalled();
    expect(prisma.serverCommand.create).not.toHaveBeenCalled();
    expect(audit.log).not.toHaveBeenCalled();
  });
});

describe('fichiers — graphiste : pack Nexo et ressources du créateur, en écriture', () => {
  it('ses racines disent où il écrit', async () => {
    const { service } = monter();
    const s = service.scopesFor(Role.GRAPHISTE);
    expect(s.canWrite).toBe(true);
    expect(s.roots.filter((r) => !r.lecture).map((r) => r.path)).toEqual([
      'plugins/Nexo/pack',
      'plugins/ShinobiCore/creator-assets',
    ]);
    const ecriture = async (dossier: string) =>
      (await service.list(Role.GRAPHISTE, dossier)).ecriture;
    expect(await ecriture('plugins/Nexo/pack/assets')).toBe(true);
    expect(await ecriture('plugins/Nexo/items')).toBe(false);
    expect(await ecriture('')).toBe(false);
  });

  it('écrit dans ses deux dossiers', async () => {
    const { service, sftp } = monter();
    await service.upload(Role.GRAPHISTE, 'g1', PACK, envoi());
    await service.upload(Role.GRAPHISTE, 'g1', CREATEUR, envoi());
    expect(sftp).toHaveBeenCalledTimes(2);
  });

  // Un objet Nexo peut lancer des commandes en console : écrire dans `items`
  // vaudrait un accès à la console, que ce grade n'a pas.
  it('n’écrit nulle part où un fichier peut lancer une commande', async () => {
    const { service, sftp } = monter();
    for (const chemin of [
      NEXO,
      'plugins/Nexo/pack/../items/kunai.yml',
      'plugins/Nexo/glyphs/a.yml',
      'plugins/Nexo/recipes/a.yml',
      'plugins/Nexo/pack2/a.yml',
      'plugins/Nexo',
      CLES,
      'plugins/ShinobiCore/emotes/a.json',
    ]) {
      for (const essai of [
        () => service.write(Role.GRAPHISTE, 'g1', chemin, 'a: 1'),
        () => service.upload(Role.GRAPHISTE, 'g1', chemin, envoi()),
        () => service.remove(Role.GRAPHISTE, 'g1', chemin),
        () => service.mkdir(Role.GRAPHISTE, 'g1', chemin),
        () => service.move(Role.GRAPHISTE, 'g1', PACK, chemin),
        () => service.move(Role.GRAPHISTE, 'g1', chemin, `${PACK}2`),
      ]) {
        await expect(essai()).rejects.toBeInstanceOf(ForbiddenException);
      }
    }
    await expect(
      service.createAnimatedItem(
        Role.GRAPHISTE,
        'g1',
        { id: 'kunai' },
        envoi(),
      ),
    ).rejects.toBeInstanceOf(ForbiddenException);
    expect(sftp).not.toHaveBeenCalled();
  });

  it('lit les objets et les glyphes, pas le reste de Nexo', async () => {
    const { service } = monter();
    await service.list(Role.GRAPHISTE, 'plugins/Nexo/items');
    await service.list(Role.GRAPHISTE, 'plugins/Nexo/glyphs');
    for (const chemin of ['plugins/Nexo', CLES, 'plugins/Nexo/recipes']) {
      await expect(service.list(Role.GRAPHISTE, chemin)).rejects.toBeInstanceOf(
        ForbiddenException,
      );
    }
  });

  it('recharge Nexo et le créateur, rien d’autre', async () => {
    const { service } = monter();
    expect(service.reloadTargetsFor(Role.GRAPHISTE).map((c) => c.key)).toEqual([
      'nexo',
      'creator',
    ]);
    await expect(
      service.reload(Role.GRAPHISTE, 'g1', 'nexo'),
    ).resolves.toMatchObject({ queued: true });
    await expect(
      service.reload(Role.GRAPHISTE, 'g1', 'abilities'),
    ).rejects.toBeInstanceOf(ForbiddenException);
  });
});

describe('fichiers — clés de Nexo : administrateur et propriétaire seulement', () => {
  const VARIANTES = [
    CLES,
    `/${CLES}`,
    `${CLES}/`,
    'plugins/Nexo//settings.yml',
    'plugins\\Nexo\\settings.yml',
    'plugins/Nexo/items/../settings.yml',
    'plugins/Nexo/Settings.YML',
  ];

  it.each([Role.MODELISATEUR, Role.DEVELOPPEUR])(
    '%s : ni lecture ni écriture, sous aucune écriture du chemin',
    async (role) => {
      const { service, sftp } = monter();
      for (const chemin of VARIANTES) {
        for (const essai of [
          () => service.read(role, 'm1', chemin),
          () => service.write(role, 'm1', chemin, 'a: 1'),
          () => service.upload(role, 'm1', chemin, envoi()),
          () => service.remove(role, 'm1', chemin),
          () => service.move(role, 'm1', chemin, 'plugins/Nexo/items/a.yml'),
          () => service.move(role, 'm1', NEXO, chemin),
        ]) {
          await expect(essai()).rejects.toBeInstanceOf(ForbiddenException);
        }
      }
      // Déplacer le dossier entier sortirait le fichier de sa protection.
      await expect(
        service.move(
          role,
          'm1',
          'plugins/Nexo',
          'plugins/ShinobiCore/emotes/n',
        ),
      ).rejects.toBeInstanceOf(ForbiddenException);
      expect(sftp).not.toHaveBeenCalled();
    },
  );

  it.each([Role.MODELISATEUR, Role.DEVELOPPEUR])(
    '%s : tout le reste de Nexo comme avant',
    async (role) => {
      const { service, sftp } = monter();
      expect((await service.list(role, 'plugins/Nexo')).ecriture).toBe(true);
      await service.write(role, 'm1', NEXO, 'a: 1');
      await service.write(role, 'm1', 'plugins/Nexo/mechanics.yml', 'a: 1');
      await service.move(role, 'm1', NEXO, 'plugins/Nexo/items/b.yml');
      expect(sftp).toHaveBeenCalledTimes(4);
    },
  );

  it.each([Role.ADMIN, Role.OWNER])('%s : y a accès', async (role) => {
    const { service, sftp } = monter();
    await service.write(role, 'a1', CLES, 'a: 1');
    expect(sftp).toHaveBeenCalledTimes(1);
  });
});

describe('fichiers — cibles de rechargement des grades d’avant : inchangées', () => {
  it.each([
    [Role.MODELISATEUR, ['nexo', 'creator', 'emotes']],
    [Role.DEVELOPPEUR, Object.keys(RELOAD_TARGETS)],
    [Role.ADMIN, Object.keys(RELOAD_TARGETS)],
    [Role.OWNER, Object.keys(RELOAD_TARGETS)],
    [Role.MODERATOR, []],
    [Role.RESPONSABLE, []],
  ])('%s', (role, cibles) => {
    const { service } = monter();
    expect(service.reloadTargetsFor(role).map((c) => c.key)).toEqual(cibles);
  });
});
