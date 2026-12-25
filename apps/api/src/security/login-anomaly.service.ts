import { Injectable, Logger } from '@nestjs/common';
import { adresseLocale } from '../auth/debit-connexion';
import { PrismaService } from '../prisma/prisma.service';
import { WebhooksService } from '../webhooks/webhooks.service';

/**
 * Detection d'anomalies de login : compare le pays courant (lookup IP)
 * avec le `lastKnownCountry` du user. Si different ET non-null :
 *   - cree LoginAnomaly {acknowledged=false}
 *   - notifie le bot via webhook security-alert (poste embed dans
 *     #staff-security)
 *
 * MVP : on compare juste contre le dernier pays connu (un seul). En
 * v1.1 on remontera l'historique des N derniers logins via Session.
 *
 * GeoIP : ip-api.com gratuit, 45 req/min sans cle, en http seulement.
 * L'adresse de la personne part donc en clair vers un tiers : éteint par
 * défaut, allumé par REBORN_GEO_IP=1. Cache RAM TTL 24h pour limiter les
 * hits (l'IP est plus stable que ca).
 */

/** La recherche du pays d'une connexion est-elle allumée ? */
export const geoIpAllumee = (): boolean =>
  process.env.REBORN_GEO_IP?.trim() === '1';

const PAYS = new Intl.DisplayNames(['fr'], { type: 'region' });

/** « DE » → « Allemagne » ; autre chose qu'un code à deux lettres reste tel quel. */
export const nomPays = (code: string): string =>
  /^[A-Z]{2}$/.test(code) ? (PAYS.of(code) ?? code) : code;

interface GeoCacheEntry {
  countryCode: string | null;
  expiresAt: number;
}

const GEO_CACHE = new Map<string, GeoCacheEntry>();
const GEO_TTL_MS = 24 * 60 * 60 * 1000;

@Injectable()
export class LoginAnomalyService {
  private readonly logger = new Logger(LoginAnomalyService.name);

  constructor(
    private readonly prisma: PrismaService,
    private readonly webhooks: WebhooksService,
  ) {}

  /**
   * Appele apres chaque login (Microsoft launcher OU Discord staff)
   * une fois les tokens emis. Best-effort : un fail geo / webhook ne
   * bloque PAS le login. La dernière adresse connue est écrite par
   * AuthService, que la recherche du pays soit allumée ou non.
   */
  async check(userId: string, ip?: string, userAgent?: string): Promise<void> {
    // Une adresse privée ou locale n'a pas de pays et ne sort jamais d'ici.
    if (!geoIpAllumee() || !ip || adresseLocale(ip)) return;
    try {
      const user = await this.prisma.user.findUnique({
        where: { id: userId },
        select: {
          id: true,
          minecraftUsername: true,
          lastKnownCountry: true,
        },
      });
      if (!user) return;

      const pays = await this.lookupCountry(ip);
      if (!pays || pays === user.lastKnownCountry) return;

      // Premier login → pas d'anomalie, on log juste le pays.
      if (!user.lastKnownCountry) {
        await this.prisma.user.update({
          where: { id: userId },
          data: { lastKnownCountry: pays },
        });
        return;
      }

      // Anomalie : nouveau pays detecte.
      const reason = `Nouveau pays : ${nomPays(pays)} (d’habitude : ${nomPays(user.lastKnownCountry)})`;
      await this.prisma.loginAnomaly.create({
        data: {
          userId,
          ipAddress: ip,
          country: pays,
          reason,
          notifiedVia: [],
        },
      });
      this.logger.warn(`anomaly login userId=${userId} : ${reason}`);

      // Notif Discord — best-effort.
      try {
        await this.webhooks.securityAlert({
          userPseudo: user.minecraftUsername,
          userId: user.id,
          kind: 'login.new-country',
          reason,
          ip,
          country: nomPays(pays),
          userAgent,
        });
        await this.prisma.loginAnomaly.updateMany({
          where: { userId, country: pays, acknowledged: false },
          data: { notifiedVia: ['discord'] },
        });
      } catch (err) {
        this.logger.warn(
          `securityAlert webhook echec : ${(err as Error).message}`,
        );
      }

      // On maj quand meme le pays connu — sinon l'anomalie est
      // re-flag a chaque login depuis le nouveau pays. Le staff peut
      // ack l'anomalie ensuite.
      await this.prisma.user.update({
        where: { id: userId },
        data: { lastKnownCountry: pays },
      });
    } catch (err) {
      this.logger.warn(`LoginAnomaly check crash : ${(err as Error).message}`);
    }
  }

  async list(opts: { unacknowledgedOnly?: boolean; take?: number } = {}) {
    return this.prisma.loginAnomaly.findMany({
      where: opts.unacknowledgedOnly ? { acknowledged: false } : undefined,
      orderBy: { createdAt: 'desc' },
      take: opts.take ?? 100,
    });
  }

  async acknowledge(id: string): Promise<void> {
    await this.prisma.loginAnomaly.update({
      where: { id },
      data: { acknowledged: true },
    });
  }

  /** Code du pays (« FR »), null s'il reste inconnu. */
  private async lookupCountry(ip: string): Promise<string | null> {
    const now = Date.now();
    const cached = GEO_CACHE.get(ip);
    if (cached && cached.expiresAt > now) {
      return cached.countryCode;
    }
    try {
      const res = await fetch(
        `http://ip-api.com/json/${encodeURIComponent(ip)}?fields=status,countryCode`,
        { signal: AbortSignal.timeout(3000) },
      );
      if (!res.ok) throw new Error(`ip-api ${res.status}`);
      const data = (await res.json()) as {
        status?: string;
        countryCode?: string;
      };
      const countryCode =
        data.status === 'success' ? (data.countryCode ?? null) : null;
      GEO_CACHE.set(ip, { countryCode, expiresAt: now + GEO_TTL_MS });
      return countryCode;
    } catch (err) {
      this.logger.warn(`geo lookup echec ip=${ip} : ${(err as Error).message}`);
      GEO_CACHE.set(ip, {
        countryCode: null,
        expiresAt: now + 5 * 60_000, // cache court sur fail pour pas re-spammer
      });
      return null;
    }
  }
}
