import { createHmac, randomUUID } from "node:crypto";
import { config } from "./config.js";

/**
 * Client HTTP signe pour appeler les endpoints staff de l'API Reborn.
 * Le bot signe chaque requete avec REBORN_WEBHOOK_SECRET ; cote API,
 * le HmacSignatureGuard verifie (contrat REBORN-GAME-V1, le meme que le
 * serveur de jeu : apps/api/src/game/game-signature.ts). Methode, chemin,
 * date, numero unique et corps sont signes : une requete ne se rejoue pas.
 */

/** En-tetes d'une requete signee. `chemin` : tel qu'envoye, `/v1` compris. */
export function enTetesSignes(
  secret: string,
  methode: string,
  chemin: string,
  corps: string,
): Record<string, string> {
  const serveur = "bot";
  const horodatage = String(Math.floor(Date.now() / 1000));
  const nonce = randomUUID();
  const chaine = ["REBORN-GAME-V1", methode, chemin, serveur, horodatage, nonce, corps].join("\n");
  return {
    "x-reborn-server": serveur,
    "x-reborn-timestamp": horodatage,
    "x-reborn-nonce": nonce,
    "x-reborn-signature": createHmac("sha256", secret).update(chaine, "utf8").digest("hex"),
  };
}

export class ApiError extends Error {
  constructor(public readonly status: number, message: string) {
    super(message);
  }
}

/** Statut d'une candidature ou d'une de ses parties (enum AppStatus de l'API). */
export type AppStatus = "PENDING" | "APPROVED" | "REJECTED" | "NEEDS_REVISION";

/** Les deux parties de l'ÉCRIT, tranchées séparément (CANDIDATURE_ET_DOUANE.md §1.3). */
export type PartieEcrit = "HRP" | "RP";

/** Décision du staff sur une partie (PENDING n'en est pas une). */
export type DecisionEcrit = Exclude<AppStatus, "PENDING">;

/**
 * Réponse de la décision par partie (même service que le panel). Les champs
 * marqués facultatifs servent à mettre à jour les boutons ; s'ils manquent, le
 * bot laisse les boutons tels quels.
 */
export interface WhitelistPartDecisionResponse {
  id: string;
  /** Statut global : APPROVED seulement après l'oral (ou oral déjà passé sur ce compte). */
  status: AppStatus;
  hrpStatus?: AppStatus;
  rpStatus?: AppStatus;
  oralStatus?: AppStatus;
  /** Renseigné quand HRP et RP sont validés (« écrit accepté », douane à passer). */
  writtenApprovedAt?: string | null;
  reviewedAt: string | null;
  reviewNotes: string | null;
  userId: string;
}

export interface TicketStatusResponse {
  id: string;
  status: "OPEN" | "IN_PROGRESS" | "RESOLVED" | "CLOSED";
  userId: string;
  subject: string;
}

/**
 * Décision sur UNE partie de l'écrit (HRP ou RP), au nom du staff Discord
 * `actorDiscordId` : l'API retrouve son compte Reborn lié, contrôle son rôle
 * et inscrit la décision à l'audit. Même service que le panel
 * (PATCH /admin/whitelist/:id/decision). Le commentaire est VISIBLE du
 * candidat ; l'API l'exige pour « À revoir » et « Refusé ».
 *
 * Aucune décision globale (HRP et RP d'un coup) ne part plus du bot.
 */
export async function decideWhitelistPart(
  applicationId: string,
  decision: {
    part: PartieEcrit;
    status: DecisionEcrit;
    actorDiscordId: string;
    reviewNotes?: string;
  },
): Promise<WhitelistPartDecisionResponse> {
  return sendSigned("PATCH", `/staff/whitelist/${applicationId}/decision`, {
    part: decision.part,
    status: decision.status,
    actorDiscordId: decision.actorDiscordId,
    ...(decision.reviewNotes ? { reviewNotes: decision.reviewNotes } : {}),
  });
}

export async function setTicketStatus(
  ticketId: string,
  status: "IN_PROGRESS" | "RESOLVED" | "CLOSED",
): Promise<TicketStatusResponse> {
  return sendSigned("PATCH", `/staff/tickets/${ticketId}`, { status });
}

/**
 * Vrai si l'API ne connaît pas la route appelée (API pas encore à jour). À ne
 * pas confondre avec un 404 métier (« Candidature introuvable. ») : NestJS
 * répond alors « Cannot PATCH /v1/… ».
 */
export function routeAbsente(err: unknown): boolean {
  return (
    err instanceof ApiError &&
    err.status === 404 &&
    /^Cannot (GET|POST|PUT|PATCH|DELETE) \//.test(err.message)
  );
}

/** Message d'échec d'un appel à l'API, lisible par le staff. */
export function messageEchec(err: unknown): string {
  if (routeAbsente(err)) {
    return "l'API ne connaît pas encore cette action depuis Discord. Fais-la depuis le panel en attendant sa mise à jour.";
  }
  if (!(err instanceof ApiError)) return String(err);
  // Un refus de l'API est déjà écrit pour le staff ; une panne garde son code.
  return err.status < 500 ? err.message : `API ${err.status} : ${err.message}`;
}

export interface AssignmentResponse {
  kind: "whitelist" | "ticket";
  id: string;
  assignee: {
    id: string;
    minecraftUsername: string;
    discordUsername: string | null;
  } | null;
  assignedAt: string | null;
}

/** Adresse de prise en charge : `whitelist` au singulier, `tickets` au pluriel, comme dans l'API. */
function cheminAssignation(kind: "whitelist" | "ticket", id: string): string {
  return `/staff/${kind === "ticket" ? "tickets" : kind}/${id}/assign`;
}

/** Claim / release flows pour le bouton "Prendre en charge". */
export async function claimAssignment(
  kind: "whitelist" | "ticket",
  id: string,
  discordUserId: string,
  force = false,
): Promise<AssignmentResponse> {
  return sendSigned("POST", cheminAssignation(kind, id), {
    discordUserId,
    force,
  });
}

export async function releaseAssignment(
  kind: "whitelist" | "ticket",
  id: string,
  discordUserId: string,
): Promise<AssignmentResponse> {
  return sendSigned("DELETE", cheminAssignation(kind, id), {
    discordUserId,
  });
}

export type RebornRole =
  | "PLAYER"
  | "WHITELISTED"
  | "TESTEUR"
  | "BUILDER"
  | "GRAPHISTE"
  | "SCENARISTE"
  | "COMMUNITY_MANAGER"
  | "ANIMATEUR"
  | "GAME_DESIGNER"
  | "HELPER"
  | "MODELISATEUR"
  | "DEVELOPPEUR"
  | "WHITELIST_REVIEWER"
  | "MODERATOR"
  | "RESPONSABLE"
  | "ADMIN"
  | "OWNER";

export interface RoleChangeResponse {
  id: string;
  minecraftUsername: string;
  role: RebornRole;
  previousRole: RebornRole;
  changed: boolean;
}

/** `/role set` : change le rôle d'un joueur. Garde-fous côté API (l'acteur =
 *  actorDiscordId doit être ADMIN+, pas de self/pair/supérieur). */
export async function setPlayerRole(
  actorDiscordId: string,
  minecraftUsername: string,
  role: RebornRole,
): Promise<RoleChangeResponse> {
  return sendSigned("POST", "/staff/role", {
    actorDiscordId,
    minecraftUsername,
    role,
  });
}

async function sendSigned<T>(
  method: "POST" | "DELETE" | "PATCH",
  path: string,
  payload: object,
): Promise<T> {
  const body = JSON.stringify(payload);
  const url = new URL(`${config.apiBaseUrl.replace(/\/$/, "")}${path}`);
  const res = await fetch(url, {
    method,
    headers: {
      "content-type": "application/json",
      ...enTetesSignes(config.webhookSecret, method, url.pathname + url.search, body),
    },
    body,
    signal: AbortSignal.timeout(8000),
  });
  if (!res.ok) {
    let errorMessage = `${res.status}`;
    try {
      const errorBody = (await res.json()) as { message?: string | string[] };
      const m = errorBody.message;
      errorMessage = Array.isArray(m) ? m.join(", ") : m ?? errorMessage;
    } catch {
      // Reponse pas en JSON — on garde juste le status.
    }
    throw new ApiError(res.status, errorMessage);
  }
  // DELETE peut retourner du contenu (assignment dto) ou rien (204). On
  // garde JSON.parse en best-effort.
  const text = await res.text();
  if (text.length === 0) return undefined as T;
  try {
    return JSON.parse(text) as T;
  } catch {
    return undefined as T;
  }
}
