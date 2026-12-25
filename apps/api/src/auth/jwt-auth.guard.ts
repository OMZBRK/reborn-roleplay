import { ExecutionContext, Injectable } from '@nestjs/common';
import { AuthGuard } from '@nestjs/passport';

@Injectable()
export class JwtAuthGuard extends AuthGuard('jwt') {}

/**
 * Déconnexion : le jeton de prolongation suffit à fermer sa propre session,
 * même quand le jeton d'accès est échu. Sans lui, il faut un jeton d'accès.
 */
@Injectable()
export class JwtOuProlongationGuard extends JwtAuthGuard {
  canActivate(context: ExecutionContext) {
    const { body } = context
      .switchToHttp()
      .getRequest<{ body?: { refreshToken?: unknown } }>();
    if (typeof body?.refreshToken === 'string') return true;
    return super.canActivate(context);
  }
}
