import { Injectable, Logger } from '@nestjs/common';
import {
  type AdresseServeur,
  lireAdressesServeurs,
} from '../play/play.service';
import { offlineStatus, pingServer, ServerStatusDto } from './slp';

export type { ServerStatusDto };

const DEFAULT_PORT = 25565;
const PING_TIMEOUT_MS = 3000;

// Cache in-memory : la sidebar du launcher poll régulièrement et N joueurs
// connectés feraient N pings — inutile de marteler le serveur MC. 10s suffit
// pour un compteur "joueurs en ligne".
const CACHE_TTL_MS = 10_000;

/**
 * Le serveur dont on affiche l'état : celui où « Jouer » envoie les joueurs, soit
 * REBORN_SERVER_ID avec son adresse dans REBORN_SERVER_ADDRESSES (même règle que
 * PlayService). Sans l'un des deux : REBORN_SERVER_HOST, l'adresse inscrite dans le
 * launcher. `null` : aucune adresse connue.
 */
export function adresseDuStatut(
  env: Record<string, string | undefined>,
): AdresseServeur | null {
  const id = env.REBORN_SERVER_ID?.trim();
  const visee =
    id && lireAdressesServeurs(env.REBORN_SERVER_ADDRESSES).adresses.get(id);
  if (visee) return visee;

  const host = env.REBORN_SERVER_HOST?.trim();
  if (!host) return null;
  const port = Number(env.REBORN_SERVER_PORT?.trim() || DEFAULT_PORT);
  const valide = Number.isInteger(port) && port > 0 && port < 65536;
  return { host, port: valide ? port : DEFAULT_PORT };
}

interface Cached {
  data: ServerStatusDto;
  expiresAt: number;
}

@Injectable()
export class ServerStatusService {
  private readonly logger = new Logger(ServerStatusService.name);
  private cache: Cached | null = null;
  // Coalesce les pings concurrents : si plusieurs requêtes arrivent alors que
  // le cache est expiré, un seul ping part et toutes attendent son résultat.
  private inflight: Promise<ServerStatusDto> | null = null;

  async getStatus(): Promise<ServerStatusDto> {
    const now = Date.now();
    if (this.cache && this.cache.expiresAt > now) {
      return this.cache.data;
    }
    if (this.inflight) {
      return this.inflight;
    }
    this.inflight = this.fetchFresh()
      .then((data) => {
        this.cache = { data, expiresAt: Date.now() + CACHE_TTL_MS };
        return data;
      })
      .finally(() => {
        this.inflight = null;
      });
    return this.inflight;
  }

  private async fetchFresh(): Promise<ServerStatusDto> {
    const adresse = adresseDuStatut(process.env);
    // Aucune adresse connue : une réponse hors ligne bien formée, sans pinger au hasard.
    if (!adresse) return offlineStatus(new Date().toISOString());

    const dto = await pingServer(adresse.host, adresse.port, PING_TIMEOUT_MS);
    if (!dto.online) {
      this.logger.warn(
        `Serveur de jeu hors ligne ou injoignable (port ${adresse.port})`,
      );
    }
    return dto;
  }
}
