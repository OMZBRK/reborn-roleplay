import { Logger } from '@nestjs/common';
import { Prisma, PrismaClient, Role } from '@prisma/client';
import { randomUUID } from 'node:crypto';
import type { PrismaService } from '../prisma/prisma.service';
import { AuditService } from './audit.service';

// Le journal : une chaîne sans bifurcation, même quand tout s'écrit en même
// temps. Sur une base simulée, et sur un vrai Postgres si
// REBORN_TEST_DATABASE_URL en donne un (jetable et migré : la table AuditLog
// y est vidée).

type Ligne = Prisma.AuditLogUncheckedCreateInput & {
  id: string;
  createdAt: Date;
};

/** Chaque accès rend la main ; le verrou se rend à la fin de la transaction. */
function creerMemoire() {
  let lignes: Ligne[] = [];
  let file = Promise.resolve();
  const pause = () => new Promise<void>((r) => setImmediate(r));
  const auditLog = {
    findFirst: async () => {
      await pause();
      return triees().at(-1) ?? null;
    },
    findMany: async () => (await pause(), triees()),
    create: async ({ data }: { data: Ligne }) => {
      await pause();
      // Comme la colonne jsonb : ni `undefined`, ni objet Date.
      const metadata = JSON.parse(
        JSON.stringify(data.metadata),
      ) as Prisma.InputJsonValue;
      lignes.push({ ...data, id: randomUUID(), metadata });
    },
    update: async (q: { where: { id: string }; data: Partial<Ligne> }) => {
      await pause();
      Object.assign(lignes.find((l) => l.id === q.where.id)!, q.data);
    },
    delete: async (q: { where: { id: string } }) => {
      await pause();
      lignes = lignes.filter((l) => l.id !== q.where.id);
    },
    deleteMany: async () => {
      await pause();
      lignes = [];
    },
  };
  const triees = () =>
    [...lignes].sort(
      (a, b) => +a.createdAt - +b.createdAt || (a.id < b.id ? -1 : 1),
    );
  const $transaction = async (faire: (tx: unknown) => Promise<unknown>) => {
    let rendre = () => {};
    const $executeRaw = async (sql: TemplateStringsArray) => {
      if (!sql.join('').includes('pg_advisory_xact_lock'))
        throw new Error('sans verrou');
      const avant = file;
      file = new Promise((r) => (rendre = r));
      await avant;
    };
    try {
      return await faire({ auditLog, $executeRaw });
    } finally {
      rendre();
    }
  };
  return { auditLog, $transaction } as unknown as PrismaClient;
}

const ADRESSE = process.env.REBORN_TEST_DATABASE_URL;

const BASES: Array<[string, () => PrismaClient]> = [
  ['base simulée', creerMemoire],
];
if (ADRESSE) {
  BASES.push([
    'vrai Postgres',
    () => new PrismaClient({ datasourceUrl: ADRESSE }),
  ]);
}

describe.each(BASES)('journal — %s', (nom, ouvrir) => {
  const base = ouvrir();
  const audit = new AuditService(base as unknown as PrismaService);
  const reel = nom === 'vrai Postgres';
  let acteur = 'acteur';

  const noter = (action: string, metadata: Record<string, unknown> = {}) =>
    audit.logStrict({ actorId: acteur, action, metadata, source: 'system' });
  const lire = () =>
    base.auditLog.findMany({ orderBy: [{ createdAt: 'asc' }, { id: 'asc' }] });
  const intact = (entrees: number) => ({ entrees, alterees: [], croisees: [] });

  beforeAll(async () => {
    if (!reel) return;
    const compte = await base.user.create({
      data: {
        minecraftUuid: randomUUID(),
        minecraftUsername: 'EssaiJournal',
        msAccountId: `essai:${randomUUID()}`,
        role: Role.ADMIN,
      },
    });
    acteur = compte.id;
  });
  beforeEach(() => base.auditLog.deleteMany());
  afterEach(() => jest.restoreAllMocks());
  afterAll(async () => {
    if (!reel) return;
    await base.auditLog.deleteMany();
    await base.user.delete({ where: { id: acteur } });
    await base.$disconnect();
  });

  it('50 écritures en même temps : une seule chaîne, aucune perdue', async () => {
    await Promise.all(
      Array.from({ length: 50 }, (_, i) => noter('essai.rafale', { i })),
    );
    const lignes = await lire();
    expect(new Set(lignes.map((l) => l.previousHash)).size).toBe(50);
    expect(new Set(lignes.map((l) => +l.createdAt)).size).toBe(50);
    expect(await audit.verifyChain()).toEqual(intact(50));
  });

  it('même milliseconde, horloge reculée : l’ordre reste celui de l’écriture', async () => {
    const heures = [1_000_000, 1_000_000, 999_000, 1_000_000];
    for (const [i, heure] of heures.entries()) {
      jest.spyOn(Date, 'now').mockReturnValue(heure);
      await noter(`essai.${i}`);
    }
    const lignes = await lire();
    expect(lignes.map((l) => l.action)).toEqual([
      'essai.0',
      'essai.1',
      'essai.2',
      'essai.3',
    ]);
    expect(+lignes[3].createdAt).toBe(1_000_003);
    expect(await audit.verifyChain()).toEqual(intact(4));
  });

  it('un champ `undefined` ou une date se retrouvent à la relecture', async () => {
    await noter('essai', { vide: undefined, le: new Date(0), l: [undefined] });
    expect((await lire())[0].metadata).toEqual({
      le: '1970-01-01T00:00:00.000Z',
      l: [null],
    });
    expect(await audit.verifyChain()).toEqual(intact(1));
  });

  it('une entrée modifiée ou retirée se voit', async () => {
    for (let i = 0; i < 5; i++) await noter(`essai.${i}`);
    const lignes = await lire();
    await base.auditLog.update({
      where: { id: lignes[1].id },
      data: { action: 'autre' },
    });
    await base.auditLog.delete({ where: { id: lignes[3].id } });
    expect(await audit.verifyChain()).toMatchObject({
      entrees: 4,
      // La modifiée, puis celle qui suivait la retirée.
      alterees: [{ id: lignes[1].id }, { id: lignes[4].id }],
      croisees: [],
    });
  });

  it('écrites en même temps avant le verrou : signalées à part, pas comme une altération', async () => {
    const t = 1_700_000_000_000;
    // Ancienne façon : l'heure et l'entrée suivie sont celles qu'on donne.
    const ancienne = async (action: string, ms: number, suivie?: string) => {
      const ligne = {
        actorId: acteur,
        action,
        targetUserId: null,
        targetEntity: null,
        metadata: {},
      };
      const createdAt = new Date(t + ms);
      const previousHash = suivie ?? null;
      const hash = audit['computeHash']({
        ...ligne,
        previousHash,
        createdAtIso: createdAt.toISOString(),
      });
      await base.auditLog.create({
        data: { ...ligne, source: 'panel', createdAt, previousHash, hash },
      });
      return hash;
    };
    const a = await ancienne('a', 0);
    const b = await ancienne('b', 100, a);
    const c = await ancienne('c', 103, a);
    // Deux entrées à la même milliseconde, l'une après l'autre.
    const d = await ancienne('d', 60_000, c);
    const e = await ancienne('e', 60_000, d);
    await ancienne('f', 120_000, e);
    const { alterees, croisees } = await audit.verifyChain();
    expect(alterees).toEqual([]);
    expect(croisees.map((x) => x.action)).toContain('c');

    // Une minute plus tard, `b` était visible depuis longtemps. L'entrée
    // suivante est signalée aussi : elle ne suit pas l'intruse.
    await ancienne('intruse', 60_500, b);
    expect((await audit.verifyChain()).alterees).toMatchObject([
      { action: 'intruse' },
      { action: 'f' },
    ]);
  });

  it('log() ne lève jamais, logStrict() fait remonter l’échec', async () => {
    const alerte = jest.spyOn(Logger.prototype, 'warn').mockImplementation();
    const refusee = {
      actorId: acteur,
      action: 'essai',
      metadata: { n: 1n },
      source: 'system' as const,
    };
    await expect(audit.log(refusee)).resolves.toBeUndefined();
    expect(alerte).toHaveBeenCalledTimes(1);
    await expect(audit.logStrict(refusee)).rejects.toThrow();
    // Un échec ne retient pas le verrou.
    await noter('apres');
    expect(await audit.verifyChain()).toEqual(intact(1));
  });
});
