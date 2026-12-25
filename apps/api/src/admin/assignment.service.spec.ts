import { ForbiddenException, Logger } from '@nestjs/common';
import { Role, TicketCategory } from '@prisma/client';
import type { AuditService } from '../audit/audit.service';
import type { PrismaService } from '../prisma/prisma.service';
import type { WebhooksService } from '../webhooks/webhooks.service';
import { AssignmentService } from './assignment.service';

// Bouton « Prendre en charge » de Discord : aucun contrôleur ne vérifie la
// capacité avant, le service tranche donc seul d'après le grade.

function monter(role: Role, category: TicketCategory = TicketCategory.BUG) {
  const ligne = {
    id: 'x1',
    userId: 'j1',
    status: 'OPEN',
    category,
    assignedToUserId: null,
    assignedAt: null,
    assignedTo: null,
    discordMessageId: null,
  };
  const table = {
    findUnique: jest.fn(() => Promise.resolve(ligne)),
    update: jest.fn(() => Promise.resolve(ligne)),
  };
  const prisma = {
    ticket: table,
    whitelistApplication: table,
    user: {
      findUnique: jest.fn(() =>
        Promise.resolve({
          id: 's1',
          role,
          minecraftUsername: 'Renji',
          discordUsername: null,
        }),
      ),
    },
  };
  return {
    service: new AssignmentService(
      prisma as unknown as PrismaService,
      { assignmentChanged: jest.fn() } as unknown as WebhooksService,
      { log: jest.fn() } as unknown as AuditService,
    ),
    table,
  };
}

const DISCORD = { discordUserId: 'd1' };

describe('AssignmentService — prise depuis Discord', () => {
  beforeEach(() => {
    jest.spyOn(Logger.prototype, 'log').mockImplementation(() => undefined);
  });
  afterEach(() => jest.restoreAllMocks());

  it.each([Role.TESTEUR, Role.GAME_DESIGNER])(
    '%s prend un ticket « Bug », pas un autre ni une candidature',
    async (role) => {
      const bug = monter(role);
      await bug.service.claimTicket('x1', DISCORD);
      expect(bug.table.update).toHaveBeenCalled();

      const autre = monter(role, TicketCategory.REPORT_PLAYER);
      await expect(
        autre.service.claimTicket('x1', DISCORD),
      ).rejects.toBeInstanceOf(ForbiddenException);
      await expect(
        autre.service.claimWhitelist('x1', DISCORD),
      ).rejects.toBeInstanceOf(ForbiddenException);
      expect(autre.table.update).not.toHaveBeenCalled();
    },
  );

  it.each([
    Role.WHITELISTED,
    Role.BUILDER,
    Role.GRAPHISTE,
    Role.SCENARISTE,
    Role.COMMUNITY_MANAGER,
    Role.ANIMATEUR,
  ])('%s ne prend aucun dossier, message sans code de grade', async (role) => {
    const { service, table } = monter(role);
    await expect(service.claimTicket('x1', DISCORD)).rejects.toThrow(
      /^Ton grade \([A-ZÉ][a-zé]+( [a-z]+)?\) ne permet pas/,
    );
    await expect(service.claimWhitelist('x1', DISCORD)).rejects.toBeInstanceOf(
      ForbiddenException,
    );
    expect(table.update).not.toHaveBeenCalled();
  });

  it.each([Role.HELPER, Role.RESPONSABLE])(
    '%s prend un ticket et une candidature',
    async (role) => {
      const { service, table } = monter(role, TicketCategory.REPORT_PLAYER);
      await service.claimTicket('x1', DISCORD);
      await service.claimWhitelist('x1', DISCORD);
      expect(table.update).toHaveBeenCalledTimes(2);
    },
  );
});
