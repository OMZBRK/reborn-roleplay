import { Injectable, UnauthorizedException } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { PassportStrategy } from '@nestjs/passport';
import { ExtractJwt, Strategy } from 'passport-jwt';
import { PrismaService } from '../prisma/prisma.service';
import type { JwtPayload } from './auth.service';
import { DUREE_PREUVE_MS } from './double-auth';

@Injectable()
export class JwtStrategy extends PassportStrategy(Strategy, 'jwt') {
  constructor(config: ConfigService, private readonly prisma: PrismaService) {
    const secret = config.get<string>('JWT_SECRET');
    if (!secret) {
      throw new Error('JWT_SECRET manquant dans .env');
    }
    super({
      jwtFromRequest: ExtractJwt.fromAuthHeaderAsBearerToken(),
      secretOrKey: secret,
      issuer: config.get('JWT_ISSUER', 'reborn-rp'),
      audience: config.get('JWT_AUDIENCE', 'reborn-launcher'),
      ignoreExpiration: false,
    });
  }

  async validate(payload: JwtPayload) {
    // On verifie que l'utilisateur existe toujours et n'est pas banni.
    const user = await this.prisma.user.findUnique({
      where: { id: payload.sub },
      select: { id: true, banned: true, role: true, minecraftUuid: true },
    });
    if (!user || user.banned) throw new UnauthorizedException();
    return {
      sub: user.id,
      uuid: user.minecraftUuid,
      role: user.role,
      mfa: payload.mfa === true && (await this.preuveEnBase(payload)),
      famille: payload.fam,
      panelLe: payload.panelLe,
    };
  }

  /**
   * La preuve du jeton vaut encore : session toujours ouverte, code de moins de
   * 12 heures. Se déconnecter la retire donc tout de suite. Lu seulement pour un
   * jeton qui l'annonce.
   */
  private async preuveEnBase(payload: JwtPayload): Promise<boolean> {
    if (!payload.fam) return false;
    const session = await this.prisma.session.findFirst({
      where: {
        userId: payload.sub,
        familyId: payload.fam,
        revokedAt: null,
        doubleAuthLe: { gt: new Date(Date.now() - DUREE_PREUVE_MS) },
      },
      select: { id: true },
    });
    return session !== null;
  }
}
