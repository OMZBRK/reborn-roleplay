import { createParamDecorator, ExecutionContext } from '@nestjs/common';
import type { Role } from '@prisma/client';

export interface RequestUser {
  sub: string;
  uuid: string;
  role: Role;
  /** Session ouverte, avec un code à six chiffres de moins de 12 heures (double-auth.ts). */
  mfa?: boolean;
  /** Famille de cette session (`Session.familyId`). */
  famille?: string;
  /** Heure de la connexion au panel par Discord (ms) ; absente après une prolongation, et au launcher. */
  panelLe?: number;
}

export const CurrentUser = createParamDecorator(
  (_data: unknown, ctx: ExecutionContext): RequestUser => {
    const request = ctx.switchToHttp().getRequest<{ user: RequestUser }>();
    return request.user;
  },
);
