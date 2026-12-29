import { MessageAuthor, Prisma } from '@prisma/client';

/**
 * Tickets à lire d'un joueur : ceux qui ont une réponse du staff arrivée depuis
 * sa dernière lecture des tickets (`User.ticketsReadAt`, null = jamais lus). La
 * pastille « tickets » de /v1/me/badges les compte, et la liste /v1/tickets les
 * marque (`unread`). La date de lecture vaut pour tout le compte : le launcher
 * l'avance dès qu'une conversation est à l'écran (0.4.3 : dès l'ouverture de la
 * page) et garde lui-même les autres tickets à lire.
 */
export function ticketsALire(userId: string, ticketsReadAt: Date | null) {
  return {
    userId,
    messages: {
      some: {
        authorType: MessageAuthor.STAFF,
        createdAt: { gt: ticketsReadAt ?? new Date(0) },
      },
    },
  } satisfies Prisma.TicketWhereInput;
}
