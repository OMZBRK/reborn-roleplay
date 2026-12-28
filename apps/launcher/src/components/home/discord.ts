import { useState } from "react";
import { openUrl } from "@tauri-apps/plugin-opener";
import { usePolling } from "../../hooks/use-polling";
import { DISCORD_INVITE_URL, fetchDiscordCommunity, type DiscordCommunity } from "../../lib/content";
import { isTauri } from "../../lib/tauri";

// Le Discord officiel : l'invitation, et le vrai nombre de membres en ligne (endpoint
// public /menu/panel, l'API lit l'invitation et garde le compteur 5 min).

const SONDAGE_MS = 120_000;
/** API injoignable : dernier compteur gardé au plus 30 min, comme l'API de son côté (DISCORD_STALE_MAX_MS). */
const GARDE_MS = 30 * 60_000;

/** Ouvre une invitation Discord dans le navigateur du système. */
export async function openDiscordInvite(url: string = DISCORD_INVITE_URL): Promise<void> {
  if (!isTauri) {
    // vite dev dans un simple navigateur : pas de plugin opener.
    window.open(url, "_blank", "noopener,noreferrer");
    return;
  }
  await openUrl(url);
}

let dernier: { quand: number; data: DiscordCommunity } | null = null;
const recent = () => (dernier && Date.now() - dernier.quand < GARDE_MS ? dernier.data : null);

/** Le compteur du Discord ; null s'il n'est pas connu (l'invitation, elle, marche toujours). */
export function useDiscord(): DiscordCommunity | null {
  const [discord, setDiscord] = useState(recent);
  usePolling(async (signal) => {
    try {
      const data = await fetchDiscordCommunity();
      if (data) dernier = { quand: Date.now(), data };
      if (!signal.aborted) setDiscord(data);
    } catch (e) {
      console.warn("[discord] compteur indisponible :", e);
      if (!signal.aborted) setDiscord(recent());
    }
  }, SONDAGE_MS);
  return discord;
}
