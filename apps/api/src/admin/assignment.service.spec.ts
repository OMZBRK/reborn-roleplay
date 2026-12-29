import { isDeepStrictEqual } from 'node:util';
import {
  BadRequestException,
  ConflictException,
  ForbiddenException,
  Logger,
} from '@nestjs/common';
import { Role, TicketCategory, TicketStatus } from '@prisma/client';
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
    updateMany: jest.fn(() => Promise.resolve({ count: 1 })),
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
      expect(bug.table.updateMany).toHaveBeenCalled();

      const autre = monter(role, TicketCategory.REPORT_PLAYER);
      await expect(
        autre.service.claimTicket('x1', DISCORD),
      ).rejects.toBeInstanceOf(ForbiddenException);
      await expect(
        autre.service.claimWhitelist('x1', DISCORD),
      ).rejects.toBeInstanceOf(ForbiddenException);
      expect(autre.table.update).not.toHaveBeenCalled();
      expect(autre.table.updateMany).not.toHaveBeenCalled();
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
    expect(table.updateMany).not.toHaveBeenCalled();
  });

  it.each([Role.HELPER, Role.RESPONSABLE])(
    '%s prend un ticket et une candidature',
    async (role) => {
      const { service, table } = monter(role, TicketCategory.REPORT_PLAYER);
      await service.claimTicket('x1', DISCORD);
      expect(table.updateMany).toHaveBeenCalledTimes(1);
      await service.claimWhitelist('x1', DISCORD);
      expect(table.update).toHaveBeenCalledTimes(1);
    },
  );
});

// Le statut suit la prise en charge : sur une table simulée qui applique
// vraiment toute la condition d'écriture (`where`).

interface LigneTicket {
  id: string;
  userId: string;
  status: TicketStatus;
  category: TicketCategory;
  subject: string;
  assignedToUserId: string | null;
  assignedAt: Date | null;
  discordMessageId: string | null;
}

const STAFF = 's1';
const AUTRE = 's2';
const IL_Y_A_5H = () => new Date(Date.now() - 5 * 60 * 60 * 1000);

function monterTicket(
  depart: Partial<LigneTicket>,
  /** Ce qu'un autre a écrit juste après la lecture. */
  entreTemps?: Partial<LigneTicket>,
) {
  const ligne: LigneTicket = {
    id: 't1',
    userId: 'j1',
    status: TicketStatus.OPEN,
    category: TicketCategory.BUG,
    subject: 'Porte bloquée',
    assignedToUserId: null,
    assignedAt: null,
    discordMessageId: 'msg-1',
    ...depart,
  };
  const lue = () => ({
    ...ligne,
    assignedTo: ligne.assignedToUserId
      ? {
          id: ligne.assignedToUserId,
          minecraftUsername: 'Renji',
          discordUsername: null,
        }
      : null,
  });
  const prisma = {
    ticket: {
      findUnique: jest.fn(() => {
        const avant = lue();
        Object.assign(ligne, entreTemps);
        return Promise.resolve(avant);
      }),
      updateMany: jest.fn(
        (q: { where: Partial<LigneTicket>; data: Partial<LigneTicket> }) => {
          // Par valeur, dates comprises, comme en base.
          const encoreVrai = Object.entries(q.where).every(([cle, v]) =>
            isDeepStrictEqual(ligne[cle as keyof LigneTicket], v),
          );
          if (!encoreVrai) return Promise.resolve({ count: 0 });
          Object.assign(ligne, q.data);
          return Promise.resolve({ count: 1 });
        },
      ),
    },
    user: {
      findUnique: jest.fn((q: { where: { id: string } }) =>
        Promise.resolve({
          id: q.where.id,
          role: Role.RESPONSABLE,
          minecraftUsername: 'Renji',
          discordUsername: null,
        }),
      ),
    },
  };
  const webhooks = {
    assignmentChanged: jest.fn((p: { action: string }) =>
      Promise.resolve(void p),
    ),
    statusUpdate: jest.fn(() => Promise.resolve(undefined)),
  };
  const audit = {
    log: jest.fn((e: { action: string; metadata: Record<string, unknown> }) =>
      Promise.resolve(void e),
    ),
  };
  const service = new AssignmentService(
    prisma as unknown as PrismaService,
    webhooks as unknown as WebhooksService,
    audit as unknown as AuditService,
  );
  return { service, ligne, webhooks, audit };
}

describe('AssignmentService — statut du ticket', () => {
  beforeEach(() => {
    jest.spyOn(Logger.prototype, 'log').mockImplementation(() => undefined);
  });
  afterEach(() => jest.restoreAllMocks());

  it('prendre un ticket en attente le passe en cours : une notification, le changement au journal', async () => {
    const { service, ligne, webhooks, audit } = monterTicket({});
    await service.claimTicket('t1', { userId: STAFF });
    expect(ligne).toMatchObject({
      status: TicketStatus.IN_PROGRESS,
      assignedToUserId: STAFF,
    });
    expect(webhooks.assignmentChanged).toHaveBeenCalledTimes(1);
    expect(webhooks.assignmentChanged).toHaveBeenCalledWith(
      expect.objectContaining({ action: 'claimed', messageId: 'msg-1' }),
    );
    expect(webhooks.statusUpdate).not.toHaveBeenCalled();
    expect(audit.log).toHaveBeenCalledTimes(1);
    expect(audit.log.mock.calls[0][0]).toMatchObject({
      action: 'ticket.claim',
      metadata: {
        force: false,
        previousStatus: TicketStatus.OPEN,
        newStatus: TicketStatus.IN_PROGRESS,
      },
    });
  });

  it('reprendre de force un ticket en cours : le statut ne change pas, le journal n’en parle pas', async () => {
    const { service, ligne, audit } = monterTicket({
      status: TicketStatus.IN_PROGRESS,
      assignedToUserId: AUTRE,
      assignedAt: new Date(),
    });
    await service.claimTicket('t1', { userId: STAFF, force: true });
    expect(ligne).toMatchObject({
      status: TicketStatus.IN_PROGRESS,
      assignedToUserId: STAFF,
    });
    expect(audit.log.mock.calls[0][0].metadata).toEqual({ force: true });
  });

  it('libérer un ticket en cours le remet en attente, avec une seule notification', async () => {
    const { service, ligne, webhooks, audit } = monterTicket({
      status: TicketStatus.IN_PROGRESS,
      assignedToUserId: STAFF,
      assignedAt: new Date(),
    });
    await service.releaseTicket('t1', { userId: STAFF });
    expect(ligne).toMatchObject({
      status: TicketStatus.OPEN,
      assignedToUserId: null,
      assignedAt: null,
    });
    expect(webhooks.assignmentChanged).toHaveBeenCalledTimes(1);
    expect(webhooks.statusUpdate).not.toHaveBeenCalled();
    expect(audit.log.mock.calls[0][0]).toMatchObject({
      action: 'ticket.release',
      metadata: {
        previousStatus: TicketStatus.IN_PROGRESS,
        newStatus: TicketStatus.OPEN,
      },
    });
  });

  it('une reprise demandée par le joueur le remet en attente, avec une seule notification', async () => {
    const { service, ligne, webhooks } = monterTicket({
      status: TicketStatus.IN_PROGRESS,
      assignedToUserId: STAFF,
      assignedAt: IL_Y_A_5H(),
    });
    await service.reclaimTicketByUser('j1', 't1');
    expect(ligne).toMatchObject({
      status: TicketStatus.OPEN,
      assignedToUserId: null,
    });
    expect(webhooks.assignmentChanged).toHaveBeenCalledTimes(1);
    expect(webhooks.statusUpdate).not.toHaveBeenCalled();
  });

  it.each([TicketStatus.RESOLVED, TicketStatus.CLOSED])(
    'un ticket %s garde son statut',
    async (status) => {
      const pris = {
        status,
        assignedToUserId: STAFF,
        assignedAt: IL_Y_A_5H(),
      };
      const rendu = monterTicket(pris);
      await rendu.service.releaseTicket('t1', { userId: STAFF });
      expect(rendu.ligne).toMatchObject({ status, assignedToUserId: null });

      const { service, ligne } = monterTicket(pris);
      await expect(
        service.claimTicket('t1', { userId: STAFF }),
      ).rejects.toBeInstanceOf(BadRequestException);
      await expect(
        service.reclaimTicketByUser('j1', 't1'),
      ).rejects.toBeInstanceOf(BadRequestException);
      expect(ligne).toMatchObject(pris);
    },
  );

  // Quelqu'un d'autre a écrit entre la lecture et l'écriture : rien ne bouge,
  // personne n'est prévenu à tort.
  const pris = (depuis: Date) => ({
    status: TicketStatus.IN_PROGRESS,
    assignedToUserId: STAFF,
    assignedAt: depuis,
  });
  const parUnAutre = () => ({
    status: TicketStatus.IN_PROGRESS,
    assignedToUserId: AUTRE,
    assignedAt: new Date(),
  });
  const prendre = (s: AssignmentService) =>
    s.claimTicket('t1', { userId: STAFF });
  const liberer = (s: AssignmentService) =>
    s.releaseTicket('t1', { userId: STAFF });
  const reprendre = (s: AssignmentService) => s.reclaimTicketByUser('j1', 't1');

  it.each([
    ['prise, déjà pris par un collègue', prendre, {}, parUnAutre()],
    ['prise, résolu', prendre, {}, { status: TicketStatus.RESOLVED }],
    [
      'libération, repris par un responsable',
      liberer,
      pris(new Date()),
      parUnAutre(),
    ],
    [
      'libération, fermé',
      liberer,
      pris(new Date()),
      { status: TicketStatus.CLOSED },
    ],
    [
      'reprise du joueur, pris par un autre',
      reprendre,
      pris(IL_Y_A_5H()),
      parUnAutre(),
    ],
    [
      'reprise du joueur, repris par le même',
      reprendre,
      pris(IL_Y_A_5H()),
      { assignedAt: new Date() },
    ],
    [
      'reprise du joueur, résolu',
      reprendre,
      pris(IL_Y_A_5H()),
      { status: TicketStatus.RESOLVED },
    ],
  ])('%s entre-temps : refusé, sans effet', async (_, agir, depart, autre) => {
    const { service, ligne, webhooks, audit } = monterTicket(depart, autre);
    await expect(agir(service)).rejects.toBeInstanceOf(ConflictException);
    expect(ligne).toMatchObject({ ...depart, ...autre });
    expect(webhooks.assignmentChanged).not.toHaveBeenCalled();
    expect(audit.log).not.toHaveBeenCalled();
  });

  it('répond avec le responsable qui vient d’être écrit', async () => {
    const { service, ligne } = monterTicket({});
    expect(await prendre(service)).toEqual({
      kind: 'ticket',
      id: 't1',
      assignee: {
        id: STAFF,
        minecraftUsername: 'Renji',
        discordUsername: null,
      },
      assignedAt: ligne.assignedAt?.toISOString(),
    });
    expect(await liberer(service)).toEqual({
      kind: 'ticket',
      id: 't1',
      assignee: null,
      assignedAt: null,
    });
  });
});
