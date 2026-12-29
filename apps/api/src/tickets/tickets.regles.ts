import { MessageAuthor, Prisma } from '@prisma/client';

/**
 * Réponses du staff arrivées depuis la dernière lecture des tickets
 * (`User.ticketsReadAt`, null = jamais lus). Un ticket qui en a une est à lire :
 * la pastille « tickets » de /v1/me/badges compte ces tickets-là, et la liste
 * /v1/tickets les marque (`unread`). La date de lecture vaut pour tout le
 * compte : le launcher l'avance dès qu'une conversation est à l'écran (0.4.3 :
 * dès l'ouverture de la page) et garde lui-même les autres tickets à lire.
 */
export function reponsesALire(ticketsReadAt: Date | null) {
  return {
    authorType: MessageAuthor.STAFF,
    createdAt: { gt: ticketsReadAt ?? new Date(0) },
  } satisfies Prisma.TicketMessageWhereInput;
}
