import { Injectable } from '@nestjs/common';
import { Role } from '@prisma/client';
import { GRADES_STAFF, presenterGrade, type GradeEquipe } from '../auth/grades';
import { rangGrade } from '../auth/capacites';
import { PrismaService } from '../prisma/prisma.service';

/** Un membre de l'équipe (GET /admin/equipe). Jamais d'IP ni de pays. */
export interface MembreEquipe {
  id: string;
  minecraftUsername: string;
  minecraftUuid: string;
  role: Role;
  /** Double authentification active sur le compte. */
  doubleAuth: boolean;
  /** Dernière connexion ou prolongation de session (launcher, panel). */
  derniereActivite: string | null;
}

/** Comptes de l'équipe : un grade du staff, non banni. */
const WHERE_EQUIPE = { banned: false, role: { in: [...GRADES_STAFF] } };

/** Page « Équipe et grades » du panel (PANEL_V3 §5), en lecture seule. */
@Injectable()
export class EquipeService {
  constructor(private readonly prisma: PrismaService) {}

  /** Toute l'équipe, du grade le plus haut au plus bas, puis par pseudo. */
  async membres(): Promise<MembreEquipe[]> {
    const comptes = await this.prisma.user.findMany({
      where: WHERE_EQUIPE,
      select: {
        id: true,
        minecraftUsername: true,
        minecraftUuid: true,
        role: true,
        twoFactorEnabled: true,
        lastLoginAt: true,
      },
    });
    // Une session se renouvelle toutes les 15 min (rotation du jeton) : sa date
    // de création suit l'activité réelle, lastLoginAt seulement les connexions.
    const sessions = await this.prisma.session.groupBy({
      by: ['userId'],
      where: { userId: { in: comptes.map((c) => c.id) } },
      _max: { createdAt: true },
    });
    const vuLe = new Map(sessions.map((s) => [s.userId, s._max.createdAt]));
    return comptes
      .map((c) => ({
        id: c.id,
        minecraftUsername: c.minecraftUsername,
        minecraftUuid: c.minecraftUuid,
        role: c.role,
        doubleAuth: c.twoFactorEnabled,
        derniereActivite: plusRecente(c.lastLoginAt, vuLe.get(c.id) ?? null),
      }))
      .sort(
        (a, b) =>
          rangGrade(b.role) - rangGrade(a.role) ||
          a.minecraftUsername.localeCompare(b.minecraftUsername, 'fr'),
      );
  }

  /** Ce que chaque grade de l'équipe peut faire, avec son nombre de membres. */
  async grades(): Promise<GradeEquipe[]> {
    const lignes = await this.prisma.user.groupBy({
      by: ['role'],
      where: WHERE_EQUIPE,
      _count: { _all: true },
    });
    const parGrade = new Map(lignes.map((l) => [l.role, l._count._all]));
    return GRADES_STAFF.map((g) => presenterGrade(g, parGrade.get(g) ?? 0));
  }
}

function plusRecente(a: Date | null, b: Date | null): string | null {
  const t = Math.max(a?.getTime() ?? 0, b?.getTime() ?? 0);
  return t > 0 ? new Date(t).toISOString() : null;
}
