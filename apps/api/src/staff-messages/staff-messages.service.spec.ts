import { BadRequestException, ForbiddenException } from '@nestjs/common';
import { Role, StaffDiscordChannel } from '@prisma/client';
import type { AuditService } from '../audit/audit.service';
import type { RequestUser } from '../auth/current-user.decorator';
import type { PrismaService } from '../prisma/prisma.service';
import type { WebhooksService } from '../webhooks/webhooks.service';
import type { Canal, PingOption } from './dto/staff-messages.dto';
import type { StaffMediaService } from './staff-media.service';
import { StaffMessagesService } from './staff-messages.service';

// Annonces du builder (PANEL_V3 §5) : le salon build-updates seulement, sans
// mention générale. La garde de route laisse passer `discord.build` ; c'est le
// service qui tient la limite, donc c'est lui qu'on teste.

function monter(channel: StaffDiscordChannel) {
  const ligne = {
    id: 'm1',
    channel,
    status: 'DRAFT',
    title: 'Pont du village',
    color: '#A0182B',
    blocks: [{ texte: 'Pont du village' }],
    ping: 'aucun',
    createdByName: 'Renji',
    updatedByName: null,
    createdAt: new Date(),
    updatedAt: new Date(),
    publishedAt: null,
    removedAt: null,
    discordUrl: null,
    discordMessageId: null,
    previewMessageId: null,
  };
  const table = {
    findMany: jest.fn(() => Promise.resolve([])),
    findUnique: jest.fn(() => Promise.resolve(ligne)),
    create: jest.fn(() => Promise.resolve(ligne)),
    update: jest.fn(() => Promise.resolve(ligne)),
    delete: jest.fn(() => Promise.resolve(ligne)),
  };
  const webhooks = {
    staffMessage: jest.fn(() =>
      Promise.resolve({ messageId: 'd1', url: null }),
    ),
  };
  const service = new StaffMessagesService(
    {
      staffDiscordMessage: table,
      user: { findUnique: jest.fn(() => Promise.resolve(null)) },
    } as unknown as PrismaService,
    webhooks as unknown as WebhooksService,
    { log: jest.fn() } as unknown as AuditService,
    {
      assertAll: jest.fn(() => Promise.resolve()),
      forBot: jest.fn(() => Promise.resolve([])),
      signedUrls: jest.fn(() => ({})),
    } as unknown as StaffMediaService,
  );
  return { service, table, webhooks };
}

const compte = (role: Role) => ({ sub: 'u1', role }) as RequestUser;
const BUILDER = compte(Role.BUILDER);
const corps = (canal: Canal, ping: PingOption = 'aucun') => ({
  canal,
  ping,
  blocs: [{ texte: 'Pont du village' }],
  action: 'publier' as const,
});

describe('annonces — builder', () => {
  it('publie dans build-updates', async () => {
    const { service, webhooks } = monter(StaffDiscordChannel.BUILD_UPDATES);
    await service.create(BUILDER, corps('build-updates'));
    expect(webhooks.staffMessage).toHaveBeenCalledWith(
      expect.objectContaining({ canal: 'build-updates', ping: 'aucun' }),
    );
  });

  it.each(['annonces', 'dev-updates'] as const)(
    'ne crée rien dans %s, et n’y déplace pas un message',
    async (canal) => {
      const { service, table, webhooks } = monter(
        StaffDiscordChannel.BUILD_UPDATES,
      );
      await expect(
        service.create(BUILDER, corps(canal)),
      ).rejects.toBeInstanceOf(ForbiddenException);
      await expect(
        service.update('m1', BUILDER, corps(canal)),
      ).rejects.toBeInstanceOf(ForbiddenException);
      expect(table.create).not.toHaveBeenCalled();
      expect(table.update).not.toHaveBeenCalled();
      expect(webhooks.staffMessage).not.toHaveBeenCalled();
    },
  );

  it.each(['everyone', 'testeurs'] as const)(
    'mention « %s » refusée',
    async (ping) => {
      const { service, webhooks } = monter(StaffDiscordChannel.BUILD_UPDATES);
      await expect(
        service.create(BUILDER, corps('build-updates', ping)),
      ).rejects.toBeInstanceOf(BadRequestException);
      expect(webhooks.staffMessage).not.toHaveBeenCalled();
    },
  );

  it('ne lit, ne modifie ni ne retire le message d’un autre salon', async () => {
    const { service, table } = monter(StaffDiscordChannel.ANNONCES);
    for (const essai of [
      service.get('m1', BUILDER),
      service.update('m1', BUILDER, corps('build-updates')),
      service.remove('m1', BUILDER),
    ]) {
      await expect(essai).rejects.toThrow(
        'Ton grade ne publie que dans build-updates.',
      );
    }
    expect(table.update).not.toHaveBeenCalled();
    expect(table.delete).not.toHaveBeenCalled();
  });

  it('sa liste ne contient que build-updates, même s’il demande un autre salon', async () => {
    const { service, table } = monter(StaffDiscordChannel.BUILD_UPDATES);
    await service.list(BUILDER);
    await service.list(BUILDER, 'annonces');
    const lus = table.findMany.mock.calls.map(
      (c) =>
        (c as unknown as [{ where: { channel: { in: string[] } } }])[0].where
          .channel.in,
    );
    expect(lus).toEqual([['BUILD_UPDATES'], []]);
  });
});

describe('annonces — tous les salons avec discord.publier', () => {
  it.each([Role.COMMUNITY_MANAGER, Role.RESPONSABLE, Role.ADMIN, Role.OWNER])(
    '%s publie dans les annonces, mention générale comprise',
    async (role) => {
      const { service, table, webhooks } = monter(StaffDiscordChannel.ANNONCES);
      await service.create(compte(role), corps('annonces', 'everyone'));
      expect(webhooks.staffMessage).toHaveBeenCalled();
      await service.list(compte(role));
      expect(table.findMany).toHaveBeenCalledWith(
        expect.objectContaining({
          where: {
            channel: { in: ['ANNONCES', 'DEV_UPDATES', 'BUILD_UPDATES'] },
          },
        }),
      );
    },
  );
});
