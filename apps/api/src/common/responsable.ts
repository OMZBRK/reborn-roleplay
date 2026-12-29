import { MessageAuthor } from '@prisma/client';

/** Colonnes à lire pour nommer le responsable d'un ticket ou d'une candidature. */
export const SELECT_RESPONSABLE = {
  id: true,
  discordUserId: true,
  minecraftUsername: true,
  discordUsername: true,
} as const;

export interface Responsable {
  id: string;
  discordUserId: string | null;
  minecraftUsername: string;
  discordUsername: string | null;
}

export interface MessageSigne {
  authorType: MessageAuthor;
  authorId: string | null;
  authorName: string | null;
}

/**
 * Nom du responsable montré au joueur : celui de son dernier message dans la
 * conversation (« Mei » plutôt que son pseudo Discord « mei.helper »), sinon son
 * pseudo. Un message est le sien par identifiant seulement : son id Discord
 * (écrit depuis un fil) ou son id Reborn (écrit depuis le panel).
 * `messages` : du plus ancien au plus récent.
 */
export function nomResponsable(
  responsable: Responsable,
  messages: readonly MessageSigne[],
): string {
  const { id, discordUserId, discordUsername, minecraftUsername } = responsable;
  const sien = messages.findLast(
    (m) =>
      m.authorType === MessageAuthor.STAFF &&
      m.authorId !== null &&
      (m.authorId === id || m.authorId === discordUserId) &&
      !!m.authorName,
  );
  return sien?.authorName ?? discordUsername ?? minecraftUsername;
}
