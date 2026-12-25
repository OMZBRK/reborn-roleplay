import {
  CanActivate,
  ExecutionContext,
  Injectable,
  Logger,
  ServiceUnavailableException,
  UnauthorizedException,
} from '@nestjs/common';
import { Prisma } from '@prisma/client';
import type { Request } from 'express';
import {
  chaineASigner,
  lireEnTetes,
  secretSignataire,
  TOLERANCE_HORODATAGE_S,
} from '../game/game-signature';
import { PrismaService } from '../prisma/prisma.service';

/** `X-Reborn-Server` des requêtes du bot Discord. */
export const EMETTEUR_BOT = 'bot';

/**
 * Garde de `/v1/staff/*`, appelé par le bot Discord. Contrat `REBORN-GAME-V1`
 * (game-signature.ts) avec le secret du bot (REBORN_WEBHOOK_SECRET) et
 * l'émetteur `bot` : méthode, chemin, date, numéro unique et corps sont signés.
 * Une requête captée ne se rejoue pas, ni telle quelle ni sur une autre route.
 *
 * Le corps brut est capturé par le hook `verify` de main.ts.
 */
@Injectable()
export class HmacSignatureGuard implements CanActivate {
  private readonly logger = new Logger(HmacSignatureGuard.name);

  constructor(private readonly prisma: PrismaService) {}

  async canActivate(context: ExecutionContext): Promise<boolean> {
    const req = context
      .switchToHttp()
      .getRequest<Request & { rawBody?: Buffer }>();
    const corps = req.rawBody ?? Buffer.alloc(0);

    const secret = process.env.REBORN_WEBHOOK_SECRET;
    if (!secret) {
      this.logger.warn(
        'HmacSignatureGuard : REBORN_WEBHOOK_SECRET non configure, refuse 401.',
      );
      throw new UnauthorizedException('webhook secret manquant cote serveur');
    }

    const lus = lireEnTetes(req.headers);
    if (typeof lus === 'string') throw this.refus(lus);
    if (lus.serveur !== EMETTEUR_BOT) {
      throw this.refus('Émetteur inconnu sur les routes du bot.');
    }
    if (Math.abs(Date.now() / 1000 - lus.horodatage) > TOLERANCE_HORODATAGE_S) {
      throw this.refus(
        `Horodatage hors fenêtre (± ${TOLERANCE_HORODATAGE_S} s) : vérifie l'heure du bot.`,
      );
    }
    const chaine = chaineASigner(
      req.method,
      req.originalUrl,
      lus.serveur,
      lus.horodatageBrut,
      lus.nonce,
      corps,
    );
    if (secretSignataire([secret], chaine, lus.signature) === null) {
      throw this.refus('Signature invalide.');
    }

    // Après la signature : une requête anonyme n'écrit jamais en base. La purge
    // des numéros est celle des routes du jeu (même table).
    try {
      await this.prisma.gameRequestNonce.create({
        data: { nonce: lus.nonce, serverId: lus.serveur },
      });
    } catch (err) {
      if (
        err instanceof Prisma.PrismaClientKnownRequestError &&
        err.code === 'P2002'
      ) {
        throw this.refus('Nonce déjà utilisé : requête rejouée.');
      }
      this.logger.error(
        `nonce non enregistré (${(err as Error).message}) : requête refusée`,
      );
      throw new ServiceUnavailableException(
        'Base indisponible : réessaie dans un instant.',
      );
    }
    return true;
  }

  private refus(message: string): UnauthorizedException {
    this.logger.warn(`requête du bot refusée : ${message}`);
    return new UnauthorizedException(message);
  }
}
