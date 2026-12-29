import { invoke } from "./tauri";
import { couper } from "./texte";

// ──────────────────────────────────────────────────────
// Patch notes
// ──────────────────────────────────────────────────────

export type PatchNoteSummary = {
  id: string;
  version: string;
  title: string;
  thumbnail: string | null;
  pinned: boolean;
  publishedAt: string;
  excerpt: string;
};

/** L'API met les notes épinglées d'abord : la dernière parue, épinglée ou non. */
export const plusRecente = (notes: PatchNoteSummary[]) =>
  notes.reduce<PatchNoteSummary | undefined>(
    (a, b) => (a && Date.parse(a.publishedAt) >= Date.parse(b.publishedAt) ? a : b),
    undefined,
  );

/** Le début d'une note (220 lettres au plus dans l'API), sans les tirets de liste qu'elle y laisse. */
export const debutDeNote = (note: PatchNoteSummary, max = 220): string =>
  couper(note.excerpt.replace(/(^|\s)[-*]\s+/g, "$1"), max);

export type PatchNoteListResponse = {
  items: PatchNoteSummary[];
  total: number;
};

export type PatchNoteDetail = PatchNoteSummary & { content: string };

export async function fetchPatchnotes(
  page = 1,
  size = 10,
): Promise<PatchNoteListResponse> {
  return invoke<PatchNoteListResponse>("patchnotes_list", { page, size });
}

export async function fetchPatchnote(id: string): Promise<PatchNoteDetail> {
  return invoke<PatchNoteDetail>("patchnotes_detail", { id });
}

// ──────────────────────────────────────────────────────
// Reglement
// ──────────────────────────────────────────────────────

export type RulesDocument = {
  version: string;
  content: string;
  publishedAt: string;
};

export async function fetchRules(): Promise<RulesDocument> {
  return invoke<RulesDocument>("rules_current");
}

// ──────────────────────────────────────────────────────
// Lore
// ──────────────────────────────────────────────────────

export type LoreDocument = {
  version: string;
  content: string;
  publishedAt: string;
};

export async function fetchLore(): Promise<LoreDocument> {
  return invoke<LoreDocument>("lore_current");
}

// ──────────────────────────────────────────────────────
// Whitelist
// ──────────────────────────────────────────────────────

export type WhitelistAppStatus = "PENDING" | "APPROVED" | "REJECTED" | "NEEDS_REVISION";

// Forme d'avant la candidature v2 (whitelist_me). L'écran de la candidature
// lit lib/candidature.ts ; l'ancien envoi (submitWhitelist, sans
// formVersion) et les créneaux d'oral ont été retirés le 25/10.
export type WhitelistApplication = {
  id: string;
  status: WhitelistAppStatus;
  // L5 — statuts HRP/RP indépendants (prévalidation orale + RP).
  hrpStatus: WhitelistAppStatus;
  rpStatus: WhitelistAppStatus;
  // Étape 1
  dob: string; // ISO YYYY-MM-DD
  motivation: string;
  experience: string;
  availability: string;
  // Étape 2
  firstName: string;
  lastName: string;
  village: string;
  support: string | null;
  history: string;
  appearance: string;
  objectives: string;
  // Méta
  submittedAt: string;
  reviewedAt: string | null;
  reviewNotes: string | null;
  // Cf API C3 — flow DM bot. Si non-null, un staff a clique "Prendre
  // en charge" : le launcher peut afficher "@X depuis Yh" et, apres 4h
  // sans suite, proposer "Demander une reprise" (cf reclaimWhitelist).
  assignee: { username: string | null } | null;
  assignedAt: string | null;
};

export type WhitelistMeResponse = {
  application: WhitelistApplication | null;
};

export async function fetchWhitelistMe(): Promise<WhitelistMeResponse> {
  return invoke<WhitelistMeResponse>("whitelist_me");
}

/**
 * Libere l'assignation staff si elle date de plus de 4h et que la
 * candidature n'est pas decidee. L'API refuse avec 400 si pas eligible.
 * Cote bot, le message public du salon staff redevient disponible pour
 * un autre staff.
 */
export async function reclaimWhitelist(): Promise<void> {
  await invoke("whitelist_reclaim");
}

export async function withdrawWhitelist(): Promise<void> {
  await invoke<void>("whitelist_withdraw");
}

// ── Messages whitelist (chat staff↔candidat) ───────────────────────

export type WhitelistMessageAuthor = "USER" | "STAFF" | "SYSTEM";

export type WhitelistMessage = {
  id: string;
  applicationId: string;
  authorType: WhitelistMessageAuthor;
  authorId: string | null;
  authorName: string | null;
  content: string;
  attachments: { url: string }[];
  createdAt: string;
};

export async function fetchWhitelistMessages(): Promise<WhitelistMessage[]> {
  return invoke<WhitelistMessage[]>("whitelist_messages_list");
}

export async function postWhitelistMessage(
  content: string,
  attachmentUrls?: string[],
): Promise<WhitelistMessage> {
  return invoke<WhitelistMessage>("whitelist_messages_post", {
    content,
    attachmentUrls: attachmentUrls ?? null,
  });
}

// ──────────────────────────────────────────────────────
// Upload de pièces jointes (screenshots whitelist / tickets)
// ──────────────────────────────────────────────────────

/**
 * Upload une pièce jointe (image) et retourne son URL publique à joindre à
 * un message. Le WebView ne fait pas d'HTTP direct (cf §3.1) : on lit le
 * fichier en base64 puis on délègue le POST multipart au backend Rust.
 */
export async function uploadAttachment(file: File): Promise<string> {
  const dataBase64 = await fileToBase64(file);
  return invoke<string>("upload_attachment", {
    fileName: file.name,
    mimeType: file.type || "application/octet-stream",
    dataBase64,
  });
}

// ──────────────────────────────────────────────────────
// Badges (compteurs non-lus + monnaie)
// ──────────────────────────────────────────────────────

export type Badges = {
  unreadTickets: number;
  unreadPatchnotes: number;
  coins: number;
};

export async function fetchBadges(): Promise<Badges> {
  return invoke<Badges>("me_badges");
}

export async function markRead(
  scope: "tickets" | "patchnotes",
): Promise<Badges> {
  return invoke<Badges>("me_mark_read", { scope });
}

function fileToBase64(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => {
      // readAsDataURL → "data:<mime>;base64,XXXX" : on ne garde que le payload.
      const result = reader.result as string;
      const comma = result.indexOf(",");
      resolve(comma >= 0 ? result.slice(comma + 1) : result);
    };
    reader.onerror = () =>
      reject(reader.error ?? new Error("Lecture du fichier échouée"));
    reader.readAsDataURL(file);
  });
}

// ──────────────────────────────────────────────────────
// Tickets
// ──────────────────────────────────────────────────────

export type TicketCategory =
  | "BUG"
  | "REPORT_PLAYER"
  | "WHITELIST_APPEAL"
  | "PURCHASE_ISSUE"
  | "OTHER";

export type TicketStatus = "OPEN" | "IN_PROGRESS" | "RESOLVED" | "CLOSED";

export type TicketSummary = {
  id: string;
  category: TicketCategory;
  subject: string;
  status: TicketStatus;
  createdAt: string;
  updatedAt: string;
  lastMessagePreview: string | null;
  // Le dernier message : sa date, son auteur, et s'il attend d'être lu (réponse du staff plus
  // récente que la dernière lecture des tickets). Absents avec une API plus ancienne.
  lastMessageAt?: string | null;
  lastMessageAuthor?: string | null;
  lastMessageFromStaff?: boolean | null;
  unread?: boolean | null;
};

export type TicketMessage = {
  id: string;
  authorId: string | null;
  authorName: string | null;
  isStaff: boolean;
  content: string;
  attachments: { url: string }[];
  createdAt: string;
};

export type TicketDetail = {
  id: string;
  category: TicketCategory;
  subject: string;
  status: TicketStatus;
  createdAt: string;
  updatedAt: string;
  messages: TicketMessage[];
  // Cf C5 — assignation staff. Si != null, un staff a clique
  // "Prendre en charge" cote Discord. assignedAt > 4h → bouton
  // "Demander une reprise" disponible (reclaimTicket).
  assignee: { username: string | null } | null;
  assignedAt: string | null;
};

export async function reclaimTicket(id: string): Promise<void> {
  await invoke("tickets_reclaim", { id });
}

export async function fetchTickets(): Promise<TicketSummary[]> {
  return invoke<TicketSummary[]>("tickets_list");
}

export async function fetchTicket(id: string): Promise<TicketDetail> {
  return invoke<TicketDetail>("tickets_detail", { id });
}

export type CreateTicketInput = {
  category: TicketCategory;
  subject: string;
  message: string;
};

export async function createTicket(input: CreateTicketInput): Promise<TicketDetail> {
  return invoke<TicketDetail>("tickets_create", input);
}

export async function postTicketMessage(
  id: string,
  content: string,
  attachmentUrls?: string[],
): Promise<TicketMessage> {
  return invoke<TicketMessage>("tickets_post_message", {
    id,
    content,
    attachmentUrls: attachmentUrls ?? null,
  });
}

export async function deleteTicket(id: string): Promise<void> {
  await invoke<void>("tickets_delete", { id });
}

// ──────────────────────────────────────────────────────
// Server status
// ──────────────────────────────────────────────────────

export type ServerStatus = {
  online: boolean;
  players: { online: number; max: number };
  version: string | null;
  motd: string | null;
  latencyMs: number | null;
  fetchedAt: string;
};

export async function fetchServerStatus(): Promise<ServerStatus> {
  return invoke<ServerStatus>("server_status");
}

// ──────────────────────────────────────────────────────
// Communauté : Discord des joueurs (CANDIDATURE_ET_DOUANE §5.3)
// ──────────────────────────────────────────────────────

/** Invitation officielle (DECISIONS.md) : lien de repli si l'API n'en donne pas. */
export const DISCORD_INVITE_URL = "https://discord.gg/Nw7jpjJ6dg";

/** Compteur du Discord des joueurs (endpoint public /menu/panel, cache API). */
export type DiscordCommunity = {
  members: number;
  online: number;
  /** Invitation renvoyée par l'API (déjà filtrée côté Rust), sinon null. */
  inviteUrl: string | null;
  name: string | null;
};

/** null = compteur indisponible côté API (ou hors du launcher). */
export async function fetchDiscordCommunity(): Promise<DiscordCommunity | null> {
  return (await invoke<DiscordCommunity | null>("community_discord")) ?? null;
}

// ── Profil : modifier le nom d'affichage RP ────────────────────────
export async function updateDisplayName(displayName: string): Promise<{ displayName: string }> {
  return invoke<{ displayName: string }>("update_display_name", { displayName });
}
