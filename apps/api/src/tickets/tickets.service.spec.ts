import { ForbiddenException, Logger } from '@nestjs/common';
import { MessageAuthor, TicketCategory, TicketStatus } from '@prisma/client';
import { MeService } from '../me/me.service';
import type { PrismaService } from '../prisma/prisma.service';
import type { WebhooksService } from '../webhooks/webhooks.service';
import { TicketsService } from './tickets.service';

// Liste et détail des tickets lus par le launcher, sur une base simulée qui
// applique le compte et le filtre « à lire » : la pastille de /v1/me/badges la
// partage. Elle contient aussi le ticket d'un autre joueur, avec une réponse.

const JOUEUR = 'j1';
const AUTRE_JOUEUR = 'j2';
const HIER = new Date('2026-12-28T10:00:00Z');
const LECTURE = new Date('2026-12-28T12:00:00Z');
const DEPUIS = new Date('2026-12-28T14:00:00Z');

interface Message {
  id: string;
  authorType: MessageAuthor;
  authorId: string | null;
  authorName: string | null;
  content: string;
  attachments: unknown;
  createdAt: Date;
}

interface FiltreTickets {
  userId: string;
  messages?: { some: { authorType: MessageAuthor; createdAt: { gt: Date } } };
}

let numero = 0;
function message(m: Partial<Message>): Message {
  return {
    id: `m${++numero}`,
    authorType: MessageAuthor.USER,
    authorId: JOUEUR,
    authorName: 'Kazuki',
    content: 'Bonjour',
    attachments: [],
    createdAt: HIER,
    ...m,
  };
}
const staff = (createdAt: Date, m: Partial<Message> = {}) =>
  message({
    authorType: MessageAuthor.STAFF,
    authorId: '900',
    authorName: 'Mei',
    content: 'On regarde.',
    createdAt,
    ...m,
  });

const MEI = {
  id: 's1',
  discordUserId: '900',
  minecraftUsername: 'MeiMC',
  discordUsername: 'mei.helper',
};

function monter(
  tickets: { id: string; messages: Message[]; assignedTo?: typeof MEI }[],
  ticketsReadAt: Date | null = LECTURE,
) {
  const lignes = [
    ...tickets.map((t) => ({ ...t, userId: JOUEUR })),
    { id: 'ailleurs', userId: AUTRE_JOUEUR, messages: [staff(DEPUIS)] },
  ].map((t) => ({
    category: TicketCategory.BUG,
    subject: 'Porte bloquée',
    status: TicketStatus.OPEN,
    createdAt: HIER,
    updatedAt: HIER,
    assignedTo: null,
    assignedAt: null,
    ...t,
  }));
  const filtrer = ({ userId, messages }: FiltreTickets) =>
    lignes.filter(
      (t) =>
        t.userId === userId &&
        (!messages ||
          t.messages.some(
            (m) =>
              m.authorType === messages.some.authorType &&
              m.createdAt > messages.some.createdAt.gt,
          )),
    );
  const prisma = {
    user: {
      findUnique: jest.fn(() =>
        Promise.resolve({
          ticketsReadAt,
          patchnotesReadAt: null,
          rbCoinBalance: 0,
        }),
      ),
    },
    patchNote: { count: jest.fn(() => Promise.resolve(0)) },
    ticket: {
      findMany: jest.fn((q: { where: FiltreTickets }) =>
        Promise.resolve(
          filtrer(q.where).map((t) => ({
            ...t,
            messages: t.messages.slice(-1),
          })),
        ),
      ),
      findUnique: jest.fn((q: { where: { id: string } }) =>
        Promise.resolve(lignes.find((t) => t.id === q.where.id) ?? null),
      ),
      count: jest.fn((q: { where: FiltreTickets }) =>
        Promise.resolve(filtrer(q.where).length),
      ),
    },
  };
  return {
    prisma,
    service: new TicketsService(
      prisma as unknown as PrismaService,
      {} as unknown as WebhooksService,
    ),
    me: new MeService(prisma as unknown as PrismaService),
  };
}

describe('TicketsService — liste', () => {
  beforeEach(() => {
    jest.spyOn(Logger.prototype, 'log').mockImplementation(() => undefined);
  });
  afterEach(() => jest.restoreAllMocks());

  it('dit qui a écrit le dernier message et quand, sans retirer un ancien champ', async () => {
    const { service } = monter([
      { id: 't1', messages: [message({}), staff(DEPUIS)] },
      { id: 't2', messages: [message({ content: 'x'.repeat(200) })] },
      { id: 't3', messages: [] },
    ]);
    const [reponse, question, vide] = await service.listMine(JOUEUR);
    expect(reponse).toEqual({
      id: 't1',
      category: TicketCategory.BUG,
      subject: 'Porte bloquée',
      status: TicketStatus.OPEN,
      createdAt: HIER.toISOString(),
      updatedAt: HIER.toISOString(),
      lastMessagePreview: 'On regarde.',
      lastMessageAt: DEPUIS.toISOString(),
      lastMessageAuthor: 'Mei',
      lastMessageFromStaff: true,
      unread: true,
    });
    expect(question).toMatchObject({
      lastMessagePreview: 'x'.repeat(140),
      lastMessageAuthor: 'Kazuki',
      lastMessageFromStaff: false,
      unread: false,
    });
    expect(vide).toMatchObject({
      lastMessagePreview: null,
      lastMessageAt: null,
      lastMessageAuthor: null,
      lastMessageFromStaff: null,
      unread: false,
    });
  });

  it('le même nombre de lectures pour 20 tickets, sans compter les messages de tous les joueurs', async () => {
    const { service, prisma } = monter(
      Array.from({ length: 20 }, (_, i) => ({
        id: `t${i}`,
        messages: [staff(DEPUIS)],
      })),
    );
    expect(await service.listMine(JOUEUR)).toHaveLength(20);
    expect(prisma.ticket.findMany).toHaveBeenCalledTimes(2);
    // Un `_count` de messages se calcule sur toute la table (SQL de Prisma).
    expect(JSON.stringify(prisma.ticket.findMany.mock.calls)).not.toContain(
      '_count',
    );
    expect(prisma.user.findUnique).toHaveBeenCalledTimes(1);
    expect(prisma.ticket.findUnique).not.toHaveBeenCalled();
  });

  it.each([
    ['jamais lus', null, ['lu', 'nouveau', 'repondu']],
    ['lus entre-temps', LECTURE, ['nouveau', 'repondu']],
    ['lus à l’instant', new Date('2026-12-29T00:00:00Z'), []],
  ])(
    'à lire, tickets %s : les mêmes que la pastille',
    async (_, readAt, attendus) => {
      const { service, me } = monter(
        [
          { id: 'lu', messages: [message({}), staff(HIER)] },
          { id: 'nouveau', messages: [message({}), staff(DEPUIS)] },
          // Le joueur a écrit après la réponse, sans l'avoir ouverte.
          {
            id: 'repondu',
            messages: [staff(DEPUIS), message({ createdAt: DEPUIS })],
          },
          { id: 'sans-reponse', messages: [message({ createdAt: DEPUIS })] },
        ],
        readAt,
      );
      const liste = await service.listMine(JOUEUR);
      expect(liste.filter((t) => t.unread).map((t) => t.id)).toEqual(attendus);
      expect((await me.getBadges(JOUEUR)).unreadTickets).toBe(attendus.length);
    },
  );
});

describe('TicketsService — un joueur ne voit que ses tickets', () => {
  it('ni dans la liste, ni dans la pastille, ni en détail', async () => {
    const { service, me } = monter([{ id: 't1', messages: [message({})] }]);
    const liste = await service.listMine(JOUEUR);
    expect(liste.map((t) => t.id)).toEqual(['t1']);
    expect((await me.getBadges(JOUEUR)).unreadTickets).toBe(0);
    await expect(service.getOne(JOUEUR, 'ailleurs')).rejects.toBeInstanceOf(
      ForbiddenException,
    );
  });
});

describe('TicketsService — responsable', () => {
  it('porte le nom de ses messages, sans exposer ses identifiants', async () => {
    const { service } = monter([
      {
        id: 't1',
        assignedTo: MEI,
        messages: [message({}), staff(HIER)],
      },
    ]);
    const t = await service.getOne(JOUEUR, 't1');
    expect(t.assignee).toEqual({ username: 'Mei' });
  });

  it('sans message de lui, garde son pseudo', async () => {
    const { service } = monter([
      {
        id: 't1',
        assignedTo: MEI,
        messages: [staff(HIER, { authorId: '901', authorName: 'Raiden' })],
      },
    ]);
    const t = await service.getOne(JOUEUR, 't1');
    expect(t.assignee).toEqual({ username: 'mei.helper' });
  });
});
