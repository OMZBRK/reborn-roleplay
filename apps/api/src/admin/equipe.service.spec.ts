import { Role } from '@prisma/client';
import { CAPACITES_FIXES, capacitesDe, estStaff } from '../auth/capacites';
import { GRADES_STAFF, libelleCapacite } from '../auth/grades';
import type { PrismaService } from '../prisma/prisma.service';
import { EquipeService } from './equipe.service';

// Page « Équipe et grades » : qui est dans l'équipe, sans aucune IP, et ce que
// chaque grade peut faire, en français.

function monter() {
  const compte = (id: string, role: Role, pseudo: string, vu: Date | null) => ({
    id,
    minecraftUsername: pseudo,
    minecraftUuid: `uuid-${id}`,
    role,
    twoFactorEnabled: role === Role.ADMIN,
    lastLoginAt: vu,
  });
  const prisma = {
    user: {
      findMany: jest.fn(() =>
        Promise.resolve([
          compte('b', Role.BUILDER, 'Renji', null),
          compte(
            'm2',
            Role.MODERATOR,
            'Yuna',
            new Date('2026-12-20T10:00:00Z'),
          ),
          compte('a', Role.ADMIN, 'Ayame', new Date('2026-12-01T10:00:00Z')),
          compte(
            'm1',
            Role.MODERATOR,
            'asuka',
            new Date('2026-12-20T10:00:00Z'),
          ),
        ]),
      ),
      groupBy: jest.fn(() =>
        Promise.resolve([{ role: Role.BUILDER, _count: { _all: 3 } }]),
      ),
    },
    session: {
      groupBy: jest.fn(() =>
        Promise.resolve([
          {
            userId: 'a',
            _max: { createdAt: new Date('2026-12-24T10:00:00Z') },
          },
          {
            userId: 'm1',
            _max: { createdAt: new Date('2026-12-02T10:00:00Z') },
          },
        ]),
      ),
    },
  };
  return {
    service: new EquipeService(prisma as unknown as PrismaService),
    prisma,
  };
}

describe('EquipeService — membres', () => {
  it('du grade le plus haut au plus bas, puis par pseudo', async () => {
    const membres = await monter().service.membres();
    expect(membres.map((m) => m.minecraftUsername)).toEqual([
      'Ayame',
      'asuka',
      'Yuna',
      'Renji',
    ]);
  });

  it('dernière activité : la plus récente entre connexion et session', async () => {
    const membres = await monter().service.membres();
    expect(membres.map((m) => m.derniereActivite)).toEqual([
      '2026-12-24T10:00:00.000Z',
      '2026-12-20T10:00:00.000Z',
      '2026-12-20T10:00:00.000Z',
      null,
    ]);
    expect(membres[0].doubleAuth).toBe(true);
  });

  it('ne lit que l’équipe non bannie, et jamais d’IP ni de pays', async () => {
    const { service, prisma } = monter();
    await service.membres();
    const [requete] = prisma.user.findMany.mock.calls[0] as unknown as [
      { where: { banned: boolean; role: { in: Role[] } }; select: object },
    ];
    expect(requete.where.banned).toBe(false);
    expect([...requete.where.role.in].sort()).toEqual(
      Object.values(Role).filter(estStaff).sort(),
    );
    expect(Object.keys(requete.select).join()).not.toMatch(/ip\b|country/i);
  });
});

describe('EquipeService — grades', () => {
  it('un grade par ligne, du plus haut au plus bas, sans Joueur ni Whitelisté', async () => {
    const grades = await monter().service.grades();
    expect(grades[0].code).toBe(Role.OWNER);
    expect(grades.at(-1)?.code).toBe(Role.TESTEUR);
    expect(grades).toHaveLength(Object.values(Role).length - 2);
    expect(grades.find((g) => g.code === Role.BUILDER)?.membres).toBe(3);
    expect(grades.find((g) => g.code === Role.HELPER)?.membres).toBe(0);
  });

  it('capacités exactes, chacune avec un libellé français', async () => {
    for (const g of await monter().service.grades()) {
      expect(g.capacites.map((c) => c.code)).toEqual(capacitesDe(g.code));
      expect(g.description.length).toBeGreaterThan(0);
      for (const c of g.capacites) {
        expect(c.libelle).toMatch(/^[A-ZÉ].* .*[^.]$/);
        expect(c.libelle).not.toContain(c.code);
      }
    }
  });

  it('chaque capacité fixe a un libellé différent', () => {
    const libelles = CAPACITES_FIXES.map(libelleCapacite);
    expect(new Set(libelles).size).toBe(CAPACITES_FIXES.length);
    expect(GRADES_STAFF.every(estStaff)).toBe(true);
  });
});
