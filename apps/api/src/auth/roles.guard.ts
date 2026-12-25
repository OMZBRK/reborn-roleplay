import {
  CanActivate,
  ExecutionContext,
  ForbiddenException,
  Injectable,
} from '@nestjs/common';
import { Reflector } from '@nestjs/core';
import { CAPACITES_KEY } from './capacite.decorator';
import { aCapacite, messageRefus } from './capacites';
import type { Capacite } from './capacites';
import type { RequestUser } from './current-user.decorator';

/**
 * Garde des routes staff : au moins une des capacités de `@ExigeCapacite`
 * (PANEL_V2 §3.3). Refus en français, sans code de grade brut.
 */
@Injectable()
export class RolesGuard implements CanActivate {
  constructor(private readonly reflector: Reflector) {}

  canActivate(context: ExecutionContext): boolean {
    const capacites = this.reflector.getAllAndOverride<Capacite[] | undefined>(
      CAPACITES_KEY,
      [context.getHandler(), context.getClass()],
    );
    if (!capacites?.length) return true;

    const req = context.switchToHttp().getRequest<{ user?: RequestUser }>();
    const user = req.user;
    if (!user) {
      throw new ForbiddenException('Authentification requise.');
    }
    if (!capacites.some((c) => aCapacite(user.role, c))) {
      throw new ForbiddenException(messageRefus(capacites));
    }
    return true;
  }
}
