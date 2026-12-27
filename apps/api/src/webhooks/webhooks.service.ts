import { Injectable, Logger, OnModuleInit } from '@nestjs/common';
import { createHmac } from 'node:crypto';

/**
 * Dispatcher de webhooks signes vers le bot Discord (`apps/bot`).
 *
 * Le bot expose un serveur HTTP local qui ecoute /webhooks/whitelist et
 * /webhooks/tickets ; chaque requete est signee HMAC-SHA256(body) avec
 * `REBORN_WEBHOOK_SECRET`. La cle est partagee via le .env du monorepo.
 *
 * Best-effort : un echec d'appel ne bloque pas la creation cote API
 * (l'utilisateur a soumis sa whitelist / son ticket avec succes ; la
 * notification staff est secondaire). Les echecs sont logges en warn
 * et un futur job de retry (BullMQ via Redis) les reprendra.
 */

export interface WhitelistWebhookPayload {
  applicationId: string;
  userPseudo: string;
  userId: string;
  discordUserId: string | null;
  // Étape 1 — HRP
  // Candidature v2 (formVersion 2) : dob, motivation, experience et appearance
  // n'existent plus ; ils restent des chaînes VIDES pour l'ancien bot, qui les lit
  // sans contrôle (format inchangé).
  dob: string; // ISO datetime, '' en v2
  motivation: string;
  experience: string;
  availability: string;
  // Étape 2 — RP
  firstName: string;
  lastName: string;
  village: string;
  support: string | null;
  history: string;
  appearance: string;
  objectives: string;
  // Candidature v2 (CANDIDATURE_ET_DOUANE.md §2.3) — ajoutés, ignorés par l'ancien
  // bot. Codes ASCII des listes fermées (libellés : GET /v1/whitelist/options).
  formVersion?: number;
  playerAge?: number | null;
  rpYears?: string | null;
  narutoKnowledge?: string | null;
  discoverySource?: string | null;
  characterType?: string | null;
  characterSex?: string | null;
  characterAge?: number | null;
  /** Durée de l'enregistrement vocal joint (à écouter dans le panel), null sans voix. */
  voiceDurationSec?: number | null;
  /**
   * État des deux parties de l'écrit à l'envoi : après un renvoi « à revoir »,
   * le bot ne repropose pas une partie déjà validée.
   */
  hrpStatus?: string;
  rpStatus?: string;
}

export interface TicketWebhookPayload {
  ticketId: string;
  userPseudo: string;
  userId: string;
  category: string;
  subject: string;
  message: string;
  discordUserId: string | null;
}

// Payload pour le relais user → discord d'un message individuel posté
// dans le launcher. Utilisé pour la phase 2 (chat bidirectionnel).
export interface MessageRelayPayload {
  threadId: string;
  authorPseudo: string;
  content: string;
  attachmentUrls?: string[];
}

// Alerte securite pushee dans le salon staff. Pour l'instant un seul
// type ("login.new-country") mais on garde un champ `kind` pour
// router cote bot.
export interface SecurityAlertPayload {
  userPseudo: string;
  userId: string;
  kind: 'login.new-country' | string;
  reason: string;
  ip?: string;
  country?: string;
  userAgent?: string;
}

// Push d'un nouveau message du joueur vers le DM du staff assigne. Le
// bot fait `client.users.fetch(discordUserId).createDM().send(embed)`.
export interface DirectMessagePayload {
  discordUserId: string;
  context: {
    /**
     * `douane` : MP au CANDIDAT (rappel 1 h avant sa séance, séance annulée,
     * retrait ou report), sans bouton vers le panel (lot H).
     */
    kind: 'whitelist' | 'ticket' | 'douane';
    entityId: string;
    subject?: string;
  };
  fromPseudo: string;
  content: string;
}

/** MP à un membre du staff : des fichiers l'attendent sur le panel. */
export interface TransfertPayload {
  discordUserId: string;
  fromPseudo: string;
  /** Noms des fichiers, jamais leur contenu ni le message de l'envoi. */
  fichiers: string[];
  expireLe: string; // ISO
}

// Notif d'un changement d'assignation (claim / release / reclaim).
// Reflete cote Discord : edite le message public pour mettre/retirer
// le bouton "Prendre en charge" et marquer "Pris par X" / "Disponible".
export interface AssignmentChangedPayload {
  kind: 'whitelist' | 'ticket';
  entityId: string;
  messageId: string | null;
  action: 'claimed' | 'released';
  actorName: string;
}

// Notif que l'API envoie au bot a chaque changement de statut declenche
// cote panel staff ou launcher user. Le bot reflete cote Discord :
//
//   - flow legacy (discordThreadId set) : poste un embed recap dans le
//     thread + lock+archive si terminal.
//   - flow C3 DM (discordMessageId set) : edite le message public dans
//     le salon (badge "Statut → X") + retire les boutons.
//
// Au moins un des deux ids doit etre fourni.
export interface StatusUpdatePayload {
  kind: 'whitelist' | 'ticket';
  threadId?: string | null;
  messageId?: string | null;
  status: string;
  actorName: string;
  reason?: string;
}

export interface ModsUpdatePayload {
  count: number;
  version?: string;
  mods: string[];
}

/** Spec de cadre composants v2 (format de apps/bot/src/messages/cadre.ts). */
export interface StaffCadreSpec {
  couleur?: string;
  blocs: {
    texte?: string;
    images?: string[];
    separateur?: boolean;
    liens?: { libelle: string; url: string; emoji?: string }[];
  }[];
}

export type StaffDiscordCanal = 'annonces' | 'dev-updates' | 'build-updates';
export type StaffDiscordPing = 'aucun' | 'testeurs' | 'everyone';

/** Panel → bot : aperçu ou publication d'une annonce / dev update / build update du Discord staff. */
export interface StaffMessagePayload {
  canal: StaffDiscordCanal;
  mode: 'apercu' | 'publier';
  spec: StaffCadreSpec;
  images: { nom: string; base64: string }[];
  ping?: StaffDiscordPing;
  /** ID d'un message du bot à remplacer (supprimé après l'envoi du nouveau). */
  cleRemplacement?: string;
}

export interface StaffMessageEditPayload {
  canal: StaffDiscordCanal;
  messageId: string;
  spec: StaffCadreSpec;
  images: { nom: string; base64: string }[];
  ping?: StaffDiscordPing;
}

export interface StaffMessageDeletePayload {
  canal: StaffDiscordCanal | 'apercu';
  messageId: string;
}

export interface StaffMessageResult {
  messageId: string | null;
  channelId?: string;
  url: string | null;
  /** Aperçu sans salon de test : rendu JSON des composants. */
  rendu?: { components: unknown[]; pieces: string[] };
}

/**
 * Échec d'un appel bot qui DOIT remonter à l'appelant (contrairement aux
 * notifications best-effort). `status` = statut HTTP du bot, 0 si injoignable.
 */
export class BotWebhookError extends Error {
  constructor(
    public readonly status: number,
    message: string,
    public readonly details?: string[],
  ) {
    super(message);
  }
}

@Injectable()
export class WebhooksService implements OnModuleInit {
  private readonly logger = new Logger(WebhooksService.name);

  onModuleInit() {
    const baseUrl = process.env.REBORN_BOT_WEBHOOK_URL;
    const hasSecret = !!process.env.REBORN_WEBHOOK_SECRET;
    if (baseUrl && hasSecret) {
      this.logger.log(
        `Webhooks ACTIFS — POST ${baseUrl}/webhooks/* (HMAC OK).`,
      );
    } else {
      this.logger.warn(
        `Webhooks DESACTIVES — REBORN_BOT_WEBHOOK_URL=${baseUrl ?? '<unset>'}, REBORN_WEBHOOK_SECRET ${
          hasSecret ? 'OK' : 'manquant'
        }. Le bot Discord ne recevra rien.`,
      );
    }
  }

  async whitelistSubmitted(
    payload: WhitelistWebhookPayload,
  ): Promise<{ threadId?: string; messageId?: string } | null> {
    this.logger.log(
      `webhook whitelist → ${payload.userPseudo} (app ${payload.applicationId})`,
    );
    // C3 : le bot retourne {messageId} (message public + bouton). Legacy
    // {threadId} reste accepte pour compat avec d'anciens deploys du bot.
    return await this.dispatch<{ threadId?: string; messageId?: string }>(
      '/webhooks/whitelist',
      payload,
    );
  }

  async ticketCreated(
    payload: TicketWebhookPayload,
  ): Promise<{ threadId?: string; messageId?: string } | null> {
    this.logger.log(
      `webhook ticket → ${payload.userPseudo} cat=${payload.category} (ticket ${payload.ticketId})`,
    );
    return await this.dispatch<{ threadId?: string; messageId?: string }>(
      '/webhooks/tickets',
      payload,
    );
  }

  // Relais user → discord pour un message individuel sur une candidature
  // whitelist. Le bot répond avec l'id du message Discord créé pour qu'on
  // puisse persister discordMessageId côté API (utile pour la dedup).
  async whitelistMessageRelay(
    payload: MessageRelayPayload,
  ): Promise<{ messageId: string } | null> {
    return await this.dispatch<{ messageId: string }>(
      '/webhooks/whitelist-message',
      payload,
    );
  }

  async ticketMessageRelay(
    payload: MessageRelayPayload,
  ): Promise<{ messageId: string } | null> {
    return await this.dispatch<{ messageId: string }>(
      '/webhooks/tickets-message',
      payload,
    );
  }

  /**
   * Notifie le bot d'un changement de statut pour qu'il poste un embed
   * recap dans le thread Discord, et eventuellement lock+archive le
   * thread si le statut est terminal. Best-effort comme tout le reste :
   * un echec ne bloque pas la transaction cote API.
   */
  async statusUpdate(payload: StatusUpdatePayload): Promise<void> {
    await this.dispatch('/webhooks/status-update', payload);
  }

  async assignmentChanged(payload: AssignmentChangedPayload): Promise<void> {
    await this.dispatch('/webhooks/assignment-update', payload);
  }

  async directMessage(payload: DirectMessagePayload): Promise<void> {
    await this.dispatch('/webhooks/dm', payload);
  }

  /** Route à part de `/webhooks/dm` : un ancien bot y mettrait un lien vers un ticket. */
  async transfert(payload: TransfertPayload): Promise<void> {
    await this.dispatch('/webhooks/transfert', payload);
  }

  async securityAlert(payload: SecurityAlertPayload): Promise<void> {
    await this.dispatch('/webhooks/security-alert', payload);
  }

  /** Annonce « N mises a jour de mods disponibles » (cron Modrinth → bot Discord). */
  async modsUpdate(payload: ModsUpdatePayload): Promise<void> {
    await this.dispatch('/webhooks/mods-update', payload);
  }

  // ── Messages du panel (page « Discord ») — appels STRICTS ──────────
  // Le staff attend le résultat (lien du message, erreur de contenu) : on
  // lève BotWebhookError au lieu de journaliser et rendre null. Délai long :
  // l'envoi des images à Discord peut prendre plusieurs secondes.

  async staffMessage(
    payload: StaffMessagePayload,
  ): Promise<StaffMessageResult> {
    return this.call<StaffMessageResult>(
      '/webhooks/staff-message',
      payload,
      60_000,
    );
  }

  async staffMessageEdit(
    payload: StaffMessageEditPayload,
  ): Promise<StaffMessageResult> {
    return this.call<StaffMessageResult>(
      '/webhooks/staff-message/edit',
      payload,
      60_000,
    );
  }

  async staffMessageDelete(
    payload: StaffMessageDeletePayload,
  ): Promise<{ deleted: boolean; absent?: boolean }> {
    return this.call('/webhooks/staff-message/delete', payload, 20_000);
  }

  private async call<T>(
    path: string,
    payload: object,
    timeoutMs: number,
  ): Promise<T> {
    const baseUrl = process.env.REBORN_BOT_WEBHOOK_URL;
    const secret = process.env.REBORN_WEBHOOK_SECRET;
    if (!baseUrl || !secret) {
      throw new BotWebhookError(
        0,
        'Bot non configuré (REBORN_BOT_WEBHOOK_URL / REBORN_WEBHOOK_SECRET).',
      );
    }
    const body = JSON.stringify(payload);
    const signature = createHmac('sha256', secret).update(body).digest('hex');
    const url = `${baseUrl.replace(/\/$/, '')}${path}`;
    let res: Response;
    try {
      res = await fetch(url, {
        method: 'POST',
        headers: {
          'content-type': 'application/json',
          'x-reborn-signature': signature,
        },
        body,
        signal: AbortSignal.timeout(timeoutMs),
      });
    } catch (err) {
      this.logger.warn(
        `Webhook ${path} injoignable (${url}) : ${(err as Error).message}`,
      );
      throw new BotWebhookError(0, 'Bot Discord injoignable.');
    }
    const text = await res.text().catch(() => '');
    let parsed: unknown = null;
    try {
      parsed = text ? JSON.parse(text) : null;
    } catch {
      parsed = null;
    }
    if (!res.ok) {
      const p = (parsed ?? {}) as { error?: string; details?: string[] };
      this.logger.warn(
        `Webhook ${path} → ${res.status} : ${text.slice(0, 200)}`,
      );
      throw new BotWebhookError(
        res.status,
        p.error ?? `HTTP ${res.status}`,
        p.details,
      );
    }
    this.logger.log(`Webhook ${path} → 200 OK`);
    return parsed as T;
  }

  private async dispatch<T = unknown>(
    path: string,
    payload: object,
  ): Promise<T | null> {
    const baseUrl = process.env.REBORN_BOT_WEBHOOK_URL;
    const secret = process.env.REBORN_WEBHOOK_SECRET;
    if (!baseUrl || !secret) {
      this.logger.warn(
        `Webhook ${path} skip : REBORN_BOT_WEBHOOK_URL ou REBORN_WEBHOOK_SECRET non configure.`,
      );
      return null;
    }
    const body = JSON.stringify(payload);
    const signature = createHmac('sha256', secret).update(body).digest('hex');
    const url = `${baseUrl.replace(/\/$/, '')}${path}`;
    try {
      const res = await fetch(url, {
        method: 'POST',
        headers: {
          'content-type': 'application/json',
          'x-reborn-signature': signature,
        },
        body,
        signal: AbortSignal.timeout(5000),
      });
      if (res.ok) {
        this.logger.log(`Webhook ${path} → 200 OK`);
        try {
          return (await res.json()) as T;
        } catch {
          return null;
        }
      } else {
        const text = await res.text().catch(() => '');
        this.logger.warn(
          `Webhook ${path} → ${res.status} : ${text.slice(0, 200)}`,
        );
        return null;
      }
    } catch (err) {
      this.logger.warn(
        `Webhook ${path} echec reseau (${url}) : ${(err as Error).message}`,
      );
      return null;
    }
  }
}
