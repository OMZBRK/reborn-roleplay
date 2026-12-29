import {
  BadRequestException,
  ConflictException,
  ForbiddenException,
  Injectable,
  Logger,
  NotFoundException,
} from '@nestjs/common';
import { Role, Ticket, TicketCategory, TicketStatus } from '@prisma/client';
import { AuditService } from '../audit/audit.service';
import {
  aCapacite,
  auMoins,
  LIBELLES_GRADES,
  peutTraiterTicket,
} from '../auth/capacites';
import { PrismaService } from '../prisma/prisma.service';
import { WebhooksService } from '../webhooks/webhooks.service';

export type AssignKind = 'whitelist' | 'ticket';

// Resolution actor : soit on a un userId Reborn direct (panel staff
// avec JWT), soit on a un discordUserId snowflake (bot apres click sur
// le bouton "Prendre en charge"). On reverse-lookup vers le Reborn User
// dans le second cas.
export interface ActorRef {
  userId?: string;
  discordUserId?: string;
  /** Reprise forcée du cas d'un autre staff : capacité `prises.forcer`. */
  force?: boolean;
}

/** Apres 4h sans suite, le joueur peut reclamer la liberation du cas. */
const RECLAIM_AFTER_MS = 4 * 60 * 60 * 1000;

/**
 * Grades qui prennent un dossier depuis Discord : Helper et au-dessus, comme
 * avant les grades de l'équipe ; un ticket « Bug » s'ouvre aussi aux grades
 * qui le traitent au panel (testeur, game designer).
 */
function peutPrendre(role: Role, categorieTicket?: TicketCategory): boolean {
  return (
    auMoins(role, Role.HELPER) ||
    (categorieTicket !== undefined && peutTraiterTicket(role, categorieTicket))
  );
}

/** Ce qu'une prise ou une libération de ticket lit, puis réécrit. */
type PriseTicket = Pick<Ticket, 'status' | 'assignedToUserId' | 'assignedAt'>;

/** Pour le journal : le statut d'avant et d'après, s'il a changé. */
function changementDeStatut(avant: TicketStatus, apres: TicketStatus) {
  return avant === apres ? {} : { previousStatus: avant, newStatus: apres };
}

/**
 * Centralise la prise/liberation d'un cas (whitelist ou ticket) par
 * un staff. Trois sources de mutation :
 *
 *   1. Panel Next (JWT) : actor.userId = sub.
 *   2. Bot Discord (HMAC) : actor.discordUserId = snowflake → reverse
 *      lookup vers le User Reborn.
 *   3. Joueur lui-meme (JWT) : appelle reclaim* qui valide le delai
 *      de 4h et libere si plus rien ne bouge cote staff.
 */
@Injectable()
export class AssignmentService {
  private readonly logger = new Logger(AssignmentService.name);

  constructor(
    private readonly prisma: PrismaService,
    private readonly webhooks: WebhooksService,
    private readonly audit: AuditService,
  ) {}

  /**
   * Best-effort : notifie le bot d'un claim/release pour qu'il edite
   * le message public du salon staff (mettre/retirer le bouton
   * "Prendre en charge"). Fire-and-forget — un fail webhook ne bloque
   * pas la mutation cote API.
   */
  private notifyAssignmentChange(
    kind: AssignKind,
    entityId: string,
    messageId: string | null,
    action: 'claimed' | 'released',
    actorName: string,
  ) {
    if (!messageId) return;
    void this.webhooks
      .assignmentChanged({
        kind,
        entityId,
        messageId,
        action,
        actorName,
      })
      .catch((err) =>
        this.logger.warn(
          `assignmentChanged ${kind} ${entityId} echec : ${(err as Error).message}`,
        ),
      );
  }

  // ── Whitelist ──────────────────────────────────────────

  async claimWhitelist(applicationId: string, actor: ActorRef) {
    const app = await this.prisma.whitelistApplication.findUnique({
      where: { id: applicationId },
      include: this.assigneeInclude(),
    });
    if (!app) throw new NotFoundException('Candidature introuvable.');
    if (app.status === 'APPROVED' || app.status === 'REJECTED') {
      throw new BadRequestException(
        'Candidature déjà tranchée : elle ne peut plus être prise.',
      );
    }
    const staff = await this.resolveActor(actor);
    if (app.assignedToUserId && app.assignedToUserId !== staff.id) {
      if (!actor.force || !aCapacite(staff.role, 'prises.forcer')) {
        throw new ConflictException(
          `Déjà prise en charge par ${app.assignedTo?.minecraftUsername ?? 'un autre membre du staff'}.`,
        );
      }
    }
    const updated = await this.prisma.whitelistApplication.update({
      where: { id: applicationId },
      data: { assignedToUserId: staff.id, assignedAt: new Date() },
      include: this.assigneeInclude(),
    });
    this.logger.log(
      `whitelist ${applicationId} claim par ${staff.minecraftUsername} (id=${staff.id})`,
    );
    this.notifyAssignmentChange(
      'whitelist',
      applicationId,
      app.discordMessageId,
      'claimed',
      staff.discordUsername ?? staff.minecraftUsername,
    );
    void this.audit.log({
      actorId: staff.id,
      action: 'whitelist.claim',
      targetUserId: app.userId,
      targetEntity: `whitelist:${applicationId}`,
      metadata: { force: actor.force === true },
      source: actor.discordUserId ? 'discord' : 'panel',
    });
    return this.toAssignmentDto('whitelist', updated);
  }

  async releaseWhitelist(applicationId: string, actor: ActorRef) {
    const app = await this.prisma.whitelistApplication.findUnique({
      where: { id: applicationId },
      include: this.assigneeInclude(),
    });
    if (!app) throw new NotFoundException('Candidature introuvable.');
    if (!app.assignedToUserId) {
      // Idempotent : pas d'erreur si deja libere.
      return this.toAssignmentDto('whitelist', app);
    }
    const staff = await this.resolveActor(actor);
    const isSelf = app.assignedToUserId === staff.id;
    const isAdmin = aCapacite(staff.role, 'prises.forcer');
    if (!isSelf && !isAdmin) {
      throw new ForbiddenException(
        `Cette candidature est prise par ${app.assignedTo?.minecraftUsername ?? 'un autre membre du staff'} : seul un responsable ou un administrateur peut la reprendre.`,
      );
    }
    const updated = await this.prisma.whitelistApplication.update({
      where: { id: applicationId },
      data: { assignedToUserId: null, assignedAt: null },
      include: this.assigneeInclude(),
    });
    this.logger.log(
      `whitelist ${applicationId} release par ${staff.minecraftUsername}` +
        (isSelf ? '' : ' (force ADMIN)'),
    );
    this.notifyAssignmentChange(
      'whitelist',
      applicationId,
      app.discordMessageId,
      'released',
      staff.discordUsername ?? staff.minecraftUsername,
    );
    void this.audit.log({
      actorId: staff.id,
      action: isSelf ? 'whitelist.release' : 'whitelist.release.force',
      targetUserId: app.userId,
      targetEntity: `whitelist:${applicationId}`,
      metadata: {
        previousAssignee: app.assignedToUserId,
        force: !isSelf,
      },
      source: actor.discordUserId ? 'discord' : 'panel',
    });
    return this.toAssignmentDto('whitelist', updated);
  }

  /**
   * Joueur lui-meme libere la prise en charge si > 4h sans bouger.
   * Ne touche pas au statut de la candidature — le cas redevient simplement
   * non-assigne, et un autre staff peut le reprendre.
   */
  async reclaimWhitelistByUser(userId: string) {
    const app = await this.prisma.whitelistApplication.findUnique({
      where: { userId },
      include: this.assigneeInclude(),
    });
    if (!app) throw new NotFoundException('Aucune candidature en cours.');
    return this.reclaimGeneric('whitelist', app);
  }

  // ── Tickets ────────────────────────────────────────────

  async claimTicket(ticketId: string, actor: ActorRef) {
    const ticket = await this.prisma.ticket.findUnique({
      where: { id: ticketId },
      include: this.assigneeInclude(),
    });
    if (!ticket) throw new NotFoundException('Ticket introuvable.');
    if (ticket.status === 'CLOSED' || ticket.status === 'RESOLVED') {
      throw new BadRequestException(
        'Ce ticket est déjà résolu ou fermé : il ne peut plus être pris.',
      );
    }
    const staff = await this.resolveActor(actor, ticket.category);
    if (ticket.assignedToUserId && ticket.assignedToUserId !== staff.id) {
      if (!actor.force || !aCapacite(staff.role, 'prises.forcer')) {
        throw new ConflictException(
          `Déjà pris en charge par ${ticket.assignedTo?.minecraftUsername ?? 'un autre membre du staff'}.`,
        );
      }
    }
    // Un ticket « En attente » passe « En cours ».
    const prise = {
      status: TicketStatus.IN_PROGRESS,
      assignedToUserId: staff.id,
      assignedAt: new Date(),
    };
    await this.ecrirePrise(ticket, prise);
    this.logger.log(
      `ticket ${ticketId} claim par ${staff.minecraftUsername}`,
    );
    this.notifyAssignmentChange(
      'ticket',
      ticketId,
      ticket.discordMessageId,
      'claimed',
      staff.discordUsername ?? staff.minecraftUsername,
    );
    void this.audit.log({
      actorId: staff.id,
      action: 'ticket.claim',
      targetUserId: ticket.userId,
      targetEntity: `ticket:${ticketId}`,
      metadata: {
        force: actor.force === true,
        ...changementDeStatut(ticket.status, prise.status),
      },
      source: actor.discordUserId ? 'discord' : 'panel',
    });
    return this.toAssignmentDto('ticket', {
      ...ticket,
      ...prise,
      assignedTo: staff,
    });
  }

  async releaseTicket(ticketId: string, actor: ActorRef) {
    const ticket = await this.prisma.ticket.findUnique({
      where: { id: ticketId },
      include: this.assigneeInclude(),
    });
    if (!ticket) throw new NotFoundException('Ticket introuvable.');
    if (!ticket.assignedToUserId) {
      return this.toAssignmentDto('ticket', ticket);
    }
    const staff = await this.resolveActor(actor, ticket.category);
    const isSelf = ticket.assignedToUserId === staff.id;
    const isAdmin = aCapacite(staff.role, 'prises.forcer');
    if (!isSelf && !isAdmin) {
      throw new ForbiddenException(
        `Ce ticket est pris par ${ticket.assignedTo?.minecraftUsername ?? 'un autre membre du staff'} : seul un responsable ou un administrateur peut le reprendre.`,
      );
    }
    const updated = await this.rendreTicket(ticket);
    this.logger.log(
      `ticket ${ticketId} release par ${staff.minecraftUsername}` +
        (isSelf ? '' : ' (force ADMIN)'),
    );
    this.notifyAssignmentChange(
      'ticket',
      ticketId,
      ticket.discordMessageId,
      'released',
      staff.discordUsername ?? staff.minecraftUsername,
    );
    void this.audit.log({
      actorId: staff.id,
      action: isSelf ? 'ticket.release' : 'ticket.release.force',
      targetUserId: ticket.userId,
      targetEntity: `ticket:${ticketId}`,
      metadata: {
        previousAssignee: ticket.assignedToUserId,
        force: !isSelf,
        ...changementDeStatut(ticket.status, updated.status),
      },
      source: actor.discordUserId ? 'discord' : 'panel',
    });
    return this.toAssignmentDto('ticket', updated);
  }

  async reclaimTicketByUser(userId: string, ticketId: string) {
    const ticket = await this.prisma.ticket.findUnique({
      where: { id: ticketId },
      include: this.assigneeInclude(),
    });
    if (!ticket) throw new NotFoundException('Ticket introuvable.');
    if (ticket.userId !== userId) {
      throw new ForbiddenException("Ce ticket ne t'appartient pas.");
    }
    return this.reclaimGeneric('ticket', ticket);
  }

  // ── helpers ────────────────────────────────────────────

  /** Retire le responsable ; un ticket « En cours » redevient « En attente ». */
  private async rendreTicket<T extends PriseTicket & { id: string }>(lu: T) {
    const libre = {
      status:
        lu.status === TicketStatus.IN_PROGRESS ? TicketStatus.OPEN : lu.status,
      assignedToUserId: null,
      assignedAt: null,
    };
    await this.ecrirePrise(lu, libre);
    return { ...lu, ...libre, assignedTo: null };
  }

  /**
   * Prise ou libération d'un ticket et son statut, en une seule écriture qui
   * n'aboutit que si le ticket est encore tel qu'il a été lu. Sinon une prise
   * effacerait celle d'un collègue, une reprise du joueur retirerait le ticket
   * à celui qui vient de le prendre, et un ticket résolu ou fermé changerait de
   * main : 409, sans notification ni ligne au journal.
   *
   * Pas de notification de statut en plus de `assignmentChanged` : côté bot,
   * elle retirerait le bouton « Prendre en charge » que la libération vient de
   * remettre.
   */
  private async ecrirePrise(
    lu: PriseTicket & { id: string },
    data: PriseTicket,
  ): Promise<void> {
    const { count } = await this.prisma.ticket.updateMany({
      where: {
        id: lu.id,
        status: lu.status,
        assignedToUserId: lu.assignedToUserId,
        assignedAt: lu.assignedAt,
      },
      data,
    });
    if (count === 0) {
      throw new ConflictException(
        'Ce ticket vient de changer : regarde où il en est, puis réessaie.',
      );
    }
  }

  private async reclaimGeneric(
    kind: AssignKind,
    entity: {
      id: string;
      status: string;
      assignedToUserId: string | null;
      assignedAt: Date | null;
      assignedTo: { id: string; minecraftUsername: string } | null;
    },
  ) {
    if (
      kind === 'whitelist' &&
      (entity.status === 'APPROVED' || entity.status === 'REJECTED')
    ) {
      throw new BadRequestException(
        'Candidature déjà tranchée : pas de réclamation possible.',
      );
    }
    if (
      kind === 'ticket' &&
      (entity.status === 'RESOLVED' || entity.status === 'CLOSED')
    ) {
      throw new BadRequestException(
        'Ce ticket est déjà résolu ou fermé : pas de réclamation possible.',
      );
    }
    if (!entity.assignedAt) {
      throw new BadRequestException(
        'Personne ne s’en occupe encore : pas de réclamation possible.',
      );
    }
    const elapsed = Date.now() - entity.assignedAt.getTime();
    if (elapsed < RECLAIM_AFTER_MS) {
      const remainingMin = Math.ceil((RECLAIM_AFTER_MS - elapsed) / 60_000);
      throw new BadRequestException(
        `Réclamation possible dans ${remainingMin} min (après 4 h sans suite).`,
      );
    }
    const updated =
      kind === 'whitelist'
        ? await this.prisma.whitelistApplication.update({
            where: { id: entity.id },
            data: { assignedToUserId: null, assignedAt: null },
            include: this.assigneeInclude(),
          })
        : await this.rendreTicket({
            ...entity,
            status: entity.status as TicketStatus,
          });
    this.logger.log(
      `${kind} ${entity.id} reclame par le joueur (etait assigne a ${entity.assignedTo?.minecraftUsername ?? '?'})`,
    );
    // Reclaim joueur = release special : on emet le meme event que pour
    // un release classique, mais l'actorName indique que c'est le joueur.
    const updatedWithMsg = updated as typeof updated & {
      discordMessageId?: string | null;
    };
    this.notifyAssignmentChange(
      kind,
      entity.id,
      updatedWithMsg.discordMessageId ?? null,
      'released',
      'le joueur (réclamation 4h)',
    );
    return this.toAssignmentDto(kind, updated);
  }

  private async resolveActor(
    actor: ActorRef,
    categorieTicket?: TicketCategory,
  ) {
    if (actor.userId) {
      const user = await this.prisma.user.findUnique({
        where: { id: actor.userId },
        select: {
          id: true,
          minecraftUsername: true,
          discordUsername: true,
          role: true,
        },
      });
      if (!user) {
        throw new ForbiddenException('Compte staff introuvable.');
      }
      return user;
    }
    if (actor.discordUserId) {
      const user = await this.prisma.user.findUnique({
        where: { discordUserId: actor.discordUserId },
        select: {
          id: true,
          minecraftUsername: true,
          discordUsername: true,
          role: true,
        },
      });
      if (!user) {
        throw new ForbiddenException(
          'Aucun compte Reborn n’est lié à ce Discord : lie-le depuis le launcher.',
        );
      }
      if (!peutPrendre(user.role, categorieTicket)) {
        throw new ForbiddenException(
          `Ton grade (${LIBELLES_GRADES[user.role]}) ne permet pas de prendre un dossier.`,
        );
      }
      return user;
    }
    throw new BadRequestException('Compte staff non identifié.');
  }

  private assigneeInclude() {
    return {
      assignedTo: {
        select: { id: true, minecraftUsername: true, discordUsername: true },
      },
    } as const;
  }

  private toAssignmentDto(
    kind: AssignKind,
    entity: {
      id: string;
      assignedToUserId: string | null;
      assignedAt: Date | null;
      assignedTo: {
        id: string;
        minecraftUsername: string;
        discordUsername: string | null;
      } | null;
    },
  ) {
    return {
      kind,
      id: entity.id,
      assignee: entity.assignedTo
        ? {
            id: entity.assignedTo.id,
            minecraftUsername: entity.assignedTo.minecraftUsername,
            discordUsername: entity.assignedTo.discordUsername,
          }
        : null,
      assignedAt: entity.assignedAt?.toISOString() ?? null,
    };
  }
}
