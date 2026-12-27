import {
  HttpException,
  HttpStatus,
  Injectable,
  Logger,
  UnauthorizedException,
} from '@nestjs/common';
import { JwtService } from '@nestjs/jwt';
import { ConfigService } from '@nestjs/config';
import { randomUUID, randomBytes, createHash } from 'crypto';
import { Role, User } from '@prisma/client';
import { PrismaService } from '../prisma/prisma.service';
import { LoginAnomalyService } from '../security/login-anomaly.service';
import { auMoins, estStaff, LIBELLES_GRADES, rangGrade } from './capacites';
import { preuveValable } from './double-auth';
import { MojangService } from './mojang.service';

export interface JwtPayload {
  sub: string;            // user.id
  uuid: string;           // minecraftUuid (stable identifier)
  role: Role;
  ban?: boolean;
  /** Session ouverte au panel avec un code à six chiffres ; absent partout ailleurs. */
  mfa?: true;
  /** Famille de la session (`Session.familyId`) : dit si elle est encore ouverte. */
  fam?: string;
  /** Heure de la connexion au panel par Discord (ms) ; jamais recopiée par une prolongation. */
  panelLe?: number;
}

export interface AuthResult {
  accessToken: string;
  refreshToken: string;
  user: PublicUser;
}

export interface PublicUser {
  id: string;
  minecraftUuid: string;
  minecraftUsername: string;
  displayName: string | null;
  avatarUrl: string | null;
  role: Role;
  discord: {
    userId: string;
    username: string;
    linkedAt: string;
  } | null;
}

const REFRESH_TOKEN_TTL_DAYS = 30;

/**
 * Calcule l'UUID offline-mode tel que Paper le fait sur un serveur en
 * `online-mode=false` : MD5("OfflinePlayer:<pseudo>") avec les bits de
 * version forces a 3 (name-based MD5) et de variant a IETF (RFC 4122).
 *
 * Le resultat est un UUID v3 valide, en format dashed, donc parsable par
 * `UndashedUuid.fromStringLenient` cote MC 1.21+.
 */
export function offlineModeUuid(username: string): string {
  const md5 = createHash('md5').update(`OfflinePlayer:${username}`).digest();
  // RFC 4122 §4.3 — UUIDv3 : version 0011 dans le 7e octet, variant 10x dans le 9e.
  md5[6] = (md5[6] & 0x0f) | 0x30;
  md5[8] = (md5[8] & 0x3f) | 0x80;
  const hex = md5.toString('hex');
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}

/**
 * Convertit un UUID Mojang (32 hex sans tirets) en form 8-4-4-4-12.
 * Le schema Prisma stocke la forme dashed.
 */
function dashUuid(id: string): string {
  if (id.length === 32) {
    return `${id.slice(0, 8)}-${id.slice(8, 12)}-${id.slice(12, 16)}-${id.slice(16, 20)}-${id.slice(20)}`;
  }
  return id;
}

@Injectable()
export class AuthService {
  private readonly logger = new Logger(AuthService.name);

  constructor(
    private readonly prisma: PrismaService,
    private readonly jwt: JwtService,
    private readonly config: ConfigService,
    private readonly mojang: MojangService,
    private readonly loginAnomaly: LoginAnomalyService,
  ) {
    const { ignorees } = lireListeBeta();
    if (ignorees > 0) {
      this.logger.warn(
        `LAUNCHER_BETA_ALLOW : ${ignorees} entrée(s) ignorée(s) — seuls les UUID Minecraft (32 chiffres hexadécimaux, tirets permis) sont admis.`,
      );
    }
  }

  /**
   * Etape principale : valide le token MC contre Mojang, cree/maj le User,
   * emet un JWT Reborn + un refresh token persiste en Session.
   */
  async loginWithMinecraft(mcAccessToken: string, meta: { userAgent?: string; ip?: string }): Promise<AuthResult> {
    const profile = await this.mojang.fetchProfile(mcAccessToken);
    const uuid = dashUuid(profile.id);

    let user = await this.prisma.user.findUnique({ where: { minecraftUuid: uuid } });

    if (!user) {
      user = await this.prisma.user.create({
        data: {
          msAccountId: uuid,        // place-holder : on pourrait stocker le sub MS plus tard
          minecraftUuid: uuid,
          minecraftUsername: profile.name,
          lastLoginAt: new Date(),
          lastKnownIp: meta.ip ?? null,
        },
      });
      this.logger.log(`Nouvel utilisateur cree : ${profile.name} (${uuid})`);
    } else {
      user = await this.prisma.user.update({
        where: { id: user.id },
        data: {
          minecraftUsername: profile.name,
          lastLoginAt: new Date(),
          lastKnownIp: meta.ip ?? user.lastKnownIp,
        },
      });
    }

    if (user.banned) {
      throw new HttpException(
        `Compte banni : ${user.banReason ?? 'sans raison fournie'}`,
        HttpStatus.FORBIDDEN,
      );
    }

    this.verifierPorteBeta(user);

    const tokens = await this.issueTokens(user, meta);
    void this.loginAnomaly.check(user.id, meta.ip, meta.userAgent);
    return tokens;
  }

  /**
   * Roule le refresh token : invalide l'ancien et en emet un nouveau.
   * Detecte les replays (refresh deja revoque) -> revoque la FAMILLE du
   * token (la chaine de rotation de cette connexion), oblige a re-login sur
   * cet appareil. Les autres appareils / outils (autres familles) restent
   * connectes : avant le 15/10, un vieux launcher reste ouvert coupait toutes
   * les sessions du compte toutes les 10 min.
   *
   * `nouvelleFamille` (ADMIN / OWNER) : ouvre une famille neuve sans consommer
   * le token presente (manifest-uploader).
   */
  async refresh(
    rawRefreshToken: string,
    meta: { userAgent?: string; ip?: string },
    opts: { nouvelleFamille?: boolean } = {},
  ): Promise<AuthResult> {
    const session = await this.prisma.session.findUnique({
      where: { refreshToken: rawRefreshToken },
      include: { user: true },
    });

    if (!session) throw new UnauthorizedException('Refresh token inconnu.');

    if (session.revokedAt) {
      // Replay detecte : on revoque la famille du token (null = sessions d'avant le 15/10).
      await this.prisma.session.updateMany({
        where: { userId: session.userId, revokedAt: null, familyId: session.familyId },
        data: { revokedAt: new Date() },
      });
      throw new UnauthorizedException('Refresh token replay : sessions revoquees.');
    }

    if (session.expiresAt.getTime() < Date.now()) {
      throw new UnauthorizedException('Refresh token expire.');
    }

    if (session.user.banned) {
      throw new HttpException('Compte banni.', HttpStatus.FORBIDDEN);
    }
    // Même porte qu'à la connexion : retirer un compte de LAUNCHER_BETA_ALLOW
    // (ou relever LAUNCHER_BETA_GATE) coupe aussi ses sessions au prochain
    // rafraîchissement, au lieu de les prolonger de 30 jours.
    this.verifierPorteBeta(session.user);

    if (opts.nouvelleFamille) {
      if (session.user.role !== Role.ADMIN && session.user.role !== Role.OWNER) {
        throw new HttpException('Nouvelle famille de sessions reservee a ADMIN / OWNER.', HttpStatus.FORBIDDEN);
      }
      return this.issueTokens(session.user, meta);
    }

    // Marque l'ancienne session revoquee + emet un nouveau couple dans la meme famille.
    await this.prisma.session.update({
      where: { id: session.id },
      data: { revokedAt: new Date() },
    });

    return this.issueTokens(
      session.user,
      meta,
      session.familyId ?? session.id,
      session.doubleAuthLe,
    );
  }

  /**
   * Déconnexion du launcher (jeton d'accès seul) : ferme la famille de ce jeton,
   * pas les autres appareils ni l'uploader, qui a sa propre famille. Fermer tout
   * le compte faisait croire à un rejeu au passage suivant de l'uploader.
   * Jeton sans famille (avant le 15/10) : tout le compte, comme avant.
   */
  async logout(userId: string, famille?: string): Promise<void> {
    await this.prisma.session.updateMany({
      where: { userId, revokedAt: null, ...(famille && { familyId: famille }) },
      data: { revokedAt: new Date() },
    });
  }

  /**
   * Ferme la session de ce jeton de prolongation, et elle seule (déconnexion du
   * panel) : toute sa famille, donc aussi une copie déjà prolongée ailleurs.
   * Jeton inconnu : rien à fermer.
   */
  async fermerSession(refreshToken: string): Promise<void> {
    const session = await this.prisma.session.findUnique({
      where: { refreshToken },
      select: { id: true, userId: true, familyId: true },
    });
    if (!session) return;
    const { id, userId, familyId } = session;
    await this.prisma.session.updateMany({
      where: {
        userId,
        revokedAt: null,
        // Sans famille (avant le 15/10) : la prolongation a pris son id pour famille.
        ...(familyId ? { familyId } : { OR: [{ id }, { familyId: id }] }),
      },
      data: { revokedAt: new Date() },
    });
  }

  async getCurrentUser(userId: string): Promise<PublicUser> {
    const user = await this.prisma.user.findUnique({ where: { id: userId } });
    if (!user) throw new UnauthorizedException();
    return this.toPublic(user);
  }

  /**
   * Issue a token pair for an existing user (no MS/MC validation).
   * Used by the staff Discord-login flow once we've matched a Discord
   * identity to a Reborn user. Refuses banned users and grades without
   * `panel.acceder`. `doubleAuth` : un code à six chiffres vient d'être
   * vérifié, la session en garde la preuve (elle seule ouvre la console).
   */
  async issueTokensForUserId(
    userId: string,
    meta: { userAgent?: string; ip?: string },
    opts: { doubleAuth?: boolean } = {},
  ): Promise<AuthResult> {
    const user = await this.prisma.user.findUnique({ where: { id: userId } });
    if (!user || user.banned) {
      throw new UnauthorizedException();
    }
    this.verifierAccesPanel(user.role);
    await this.prisma.user.update({
      where: { id: user.id },
      data: { lastLoginAt: new Date(), lastKnownIp: meta.ip ?? user.lastKnownIp },
    });
    const tokens = await this.issueTokens(
      user,
      meta,
      randomUUID(),
      opts.doubleAuth ? new Date() : null,
      true,
    );
    // Detection anomalie login : nouveau pays vs lastKnownCountry.
    // Best-effort, fire-and-forget (best ne pas await pour pas
    // ralentir le login).
    void this.loginAnomaly.check(user.id, meta.ip, meta.userAgent);
    return tokens;
  }

  /**
   * Refuse un grade sans accès au panel. Message affiché tel quel sur la page
   * « Connexion refusée » : libellé du grade, jamais son code.
   */
  verifierAccesPanel(role: Role): void {
    if (estStaff(role)) return;
    throw new HttpException(
      `Ton grade (${LIBELLES_GRADES[role]}) ne donne pas accès au panel staff.`,
      HttpStatus.FORBIDDEN,
    );
  }

  /**
   * Dev-only : cree (ou reutilise) un User factice et emet un JWT,
   * sans passer par Microsoft. Utilise tant que le Client ID Azure
   * attend l'approbation Microsoft (cf docs/adr/0001-...).
   *
   * **Doit etre desactive en production** — l'endpoint controleur verifie
   * NODE_ENV avant d'appeler ce service.
   */
  async devLogin(
    username: string,
    meta: { userAgent?: string; ip?: string },
  ): Promise<AuthResult> {
    if (process.env.NODE_ENV === 'production') {
      throw new HttpException('dev-login disabled in production', HttpStatus.FORBIDDEN);
    }

    // UUID au format **offline-mode Mojang** : MD5("OfflinePlayer:<pseudo>")
    // avec version=3 (UUID v3, name-based). C'est ce qu'un serveur Paper en
    // mode offline calcule lui-meme pour ce pseudo, donc le serveur dev
    // reconnaitra le joueur. Surtout, c'est du hex strict — UndashedUuid
    // de MC 1.21+ refuse tout char non-hex et plante un NumberFormatException
    // sur l'ancien format "dev00000-...".
    const fakeUuid = offlineModeUuid(username);
    const msAccountId = `dev:${username}`;

    // On lookup par msAccountId (stable au pseudo) et non par UUID, pour
    // pouvoir migrer en silence les anciens dev users qui avaient l'UUID
    // casse "dev00000-...-OMZ000000000".
    let user = await this.prisma.user.findUnique({ where: { msAccountId } });
    if (!user) {
      user = await this.prisma.user.create({
        data: {
          msAccountId,
          minecraftUuid: fakeUuid,
          minecraftUsername: username,
          lastLoginAt: new Date(),
          lastKnownIp: meta.ip ?? null,
        },
      });
    } else {
      user = await this.prisma.user.update({
        where: { id: user.id },
        data: {
          minecraftUuid: fakeUuid, // migration silencieuse si UUID legacy.
          minecraftUsername: username,
          lastLoginAt: new Date(),
          lastKnownIp: meta.ip ?? user.lastKnownIp,
        },
      });
    }

    return this.issueTokens(user, meta);
  }

  // ──────────────────────────────────────────────────────

  /**
   * Gate beta fermee : si LAUNCHER_BETA_GATE est set (typiquement 'helper'), on
   * refuse les comptes en-dessous du role specifie. A l'ouverture publique on
   * supprime/commente la var d'env. LAUNCHER_BETA_ALLOW : comptes de test admis
   * malgre la porte, pour tester la candidature v2 et la douane avec de vrais
   * comptes PLAYER (une seule API sert prod, dev et build : la porte ne se coupe
   * pas « sur le dev »). Appliquee a la connexion ET au rafraichissement.
   * `helper` a toujours voulu dire « l'équipe » : les grades rangés sous Helper
   * (Testeur, Builder…) passent donc aussi.
   */
  private verifierPorteBeta(user: User): void {
    const gate = (process.env.LAUNCHER_BETA_GATE ?? '').trim().toUpperCase();
    if (!gate || estAdmisMalgreLaPorte(user)) return;
    const porte = gate as Role;
    if (rangGrade(porte) < 0) return;
    const admis =
      auMoins(user.role, porte) ||
      (porte === Role.HELPER && estStaff(user.role));
    if (!admis) {
      throw new HttpException(
        `Le launcher est en beta fermee. Acces reserve aux comptes ${gate}+. Patiente l'ouverture publique ou contacte un admin.`,
        HttpStatus.FORBIDDEN,
      );
    }
  }

  private async issueTokens(
    user: User,
    meta: { userAgent?: string; ip?: string },
    familyId: string = randomUUID(),
    doubleAuthLe: Date | null = null,
    connexionPanel = false,
  ): Promise<AuthResult> {
    const payload: JwtPayload = {
      sub: user.id,
      uuid: user.minecraftUuid,
      role: user.role,
      fam: familyId,
      ...(preuveValable(doubleAuthLe) && { mfa: true as const }),
      ...(connexionPanel && { panelLe: Date.now() }),
    };

    const accessToken = await this.jwt.signAsync(payload, {
      expiresIn: this.config.get('JWT_ACCESS_TTL', '15m'),
    });

    const refreshToken = randomBytes(48).toString('base64url');
    const expiresAt = new Date(Date.now() + REFRESH_TOKEN_TTL_DAYS * 24 * 3600 * 1000);

    await this.prisma.session.create({
      data: {
        id: randomUUID(),
        userId: user.id,
        refreshToken,
        userAgent: meta.userAgent,
        ipAddress: meta.ip,
        expiresAt,
        familyId,
        doubleAuthLe,
      },
    });

    return {
      accessToken,
      refreshToken,
      user: this.toPublic(user),
    };
  }

  private toPublic(user: User): PublicUser {
    return {
      id: user.id,
      minecraftUuid: user.minecraftUuid,
      minecraftUsername: user.minecraftUsername,
      displayName: user.displayName,
      avatarUrl: user.avatarUrl,
      role: user.role,
      discord:
        user.discordUserId && user.discordUsername && user.discordLinkedAt
          ? {
              userId: user.discordUserId,
              username: user.discordUsername,
              linkedAt: user.discordLinkedAt.toISOString(),
            }
          : null,
    };
  }
}

const norm = (s: string) => s.trim().toLowerCase().replace(/-/g, '');
const UUID_COMPACT = /^[0-9a-f]{32}$/;

/**
 * `LAUNCHER_BETA_ALLOW` lue : UUID Minecraft normalisés (sans tirets, en
 * minuscules), et nombre d'entrées ignorées. Seuls les UUID comptent : un
 * pseudo Minecraft change et se reprend, il pourrait admettre un autre compte.
 */
export function lireListeBeta(env: NodeJS.ProcessEnv = process.env): {
  uuids: Set<string>;
  ignorees: number;
} {
  const entrees = (env.LAUNCHER_BETA_ALLOW ?? '')
    .split(',')
    .map(norm)
    .filter((s) => s.length > 0);
  const uuids = new Set(entrees.filter((e) => UUID_COMPACT.test(e)));
  return { uuids, ignorees: entrees.length - uuids.size };
}

/**
 * `LAUNCHER_BETA_ALLOW` : liste séparée par des virgules d'UUID Minecraft
 * (avec ou sans tirets, sans casse). Un compte listé se connecte au launcher
 * malgré `LAUNCHER_BETA_GATE` ; son rôle ne change pas (la candidature et la
 * douane restent à passer). Vide = personne. Toute autre entrée (pseudo…) est
 * ignorée, avec une alerte au démarrage.
 */
export function estAdmisMalgreLaPorte(
  user: { minecraftUuid: string },
  env: NodeJS.ProcessEnv = process.env,
): boolean {
  const { uuids } = lireListeBeta(env);
  return uuids.size > 0 && uuids.has(norm(user.minecraftUuid));
}
