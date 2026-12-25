import { HttpException, Logger } from '@nestjs/common';
import { Role } from '@prisma/client';
import * as OTPAuth from 'otpauth';
import { AuthService } from './auth.service';
import type { RequestUser } from './current-user.decorator';
import { manqueDoubleAuth, refusDoubleAuth } from './double-auth';
import { JwtStrategy } from './jwt.strategy';
import {
  ESSAIS_PAR_DEFI,
  TwoFactorChallengeStore,
  TwoFactorController,
} from './twofa.controller';
import { ESSAIS_PAR_COMPTE, TwoFactorService } from './twofa.service';

// Double authentification liée à la session (PANEL_V3 §6.3) : seul un code
// vérifié à la connexion la donne. Vrais services, base et signature simulées.

const DEBUT = new Date('2026-12-25T12:00:00Z').getTime();
const SECRET = 'JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP';
const PAS_MS = 30_000;
const MINUTE = 60_000;

const code = (secret = SECRET) =>
  new OTPAuth.TOTP({
    secret: OTPAuth.Secret.fromBase32(secret),
    algorithm: 'SHA1',
    digits: 6,
    period: 30,
  }).generate({ timestamp: Date.now() });

/** Un code qui n'est juste pour aucun pas voisin. */
function fauxCode(): string {
  const justes = new Set(
    [-2, -1, 0, 1, 2].map((d) =>
      new OTPAuth.TOTP({
        secret: OTPAuth.Secret.fromBase32(SECRET),
        algorithm: 'SHA1',
        digits: 6,
        period: 30,
      }).generate({ timestamp: Date.now() + d * PAS_MS }),
    ),
  );
  return ['000000', '111111', '222222', '333333', '444444', '555555'].find(
    (c) => !justes.has(c),
  )!;
}

function monter(o: { active?: boolean } = {}) {
  const compte = {
    id: 'u1',
    minecraftUuid: 'uuid',
    minecraftUsername: 'Omar',
    role: Role.ADMIN as Role,
    banned: false,
    twoFactorSecret: o.active === false ? null : SECRET,
    twoFactorEnabled: o.active !== false,
  };
  type Session = {
    id: string;
    userId: string;
    refreshToken: string;
    doubleAuthLe: Date | null;
    familyId: string;
    expiresAt: Date;
    revokedAt?: Date | null;
  };
  const sessions: Session[] = [];
  const jetons: Array<Record<string, unknown>> = [];
  const prisma = {
    user: {
      findUnique: jest.fn(() => Promise.resolve({ ...compte })),
      update: jest.fn(({ data }: { data: object }) =>
        Promise.resolve(Object.assign(compte, data)),
      ),
    },
    session: {
      create: jest.fn(({ data }: { data: Session }) =>
        Promise.resolve(sessions.push({ revokedAt: null, ...data })),
      ),
      findUnique: jest.fn(({ where }: { where: { refreshToken: string } }) =>
        Promise.resolve({
          ...sessions.find((s) => s.refreshToken === where.refreshToken)!,
          user: compte,
        }),
      ),
      update: jest.fn(() => Promise.resolve({})),
      findFirst: jest.fn(
        ({
          where: w,
        }: {
          where: { familyId: string; doubleAuthLe: { gt: Date } };
        }) =>
          Promise.resolve(
            sessions.find(
              (s) =>
                s.familyId === w.familyId &&
                !s.revokedAt &&
                !!s.doubleAuthLe &&
                s.doubleAuthLe > w.doubleAuthLe.gt,
            ) ?? null,
          ),
      ),
      updateMany: jest.fn(({ data }: { data: object }) => {
        for (const s of sessions) Object.assign(s, data);
        return Promise.resolve({ count: sessions.length });
      }),
    },
    $transaction: (l: Promise<unknown>[]) => Promise.all(l),
  };
  const auth = new AuthService(
    prisma as never,
    {
      signAsync: (p: Record<string, unknown>) =>
        Promise.resolve(`jwt-${jetons.push(p)}`),
    } as never,
    { get: (_k: string, d: unknown) => d } as never,
    {
      fetchProfile: () => Promise.resolve({ id: 'uuid', name: 'Omar' }),
    } as never,
    { check: () => Promise.resolve() } as never,
  );
  const twofa = new TwoFactorService(
    prisma as never,
    { log: () => Promise.resolve() } as never,
  );
  const controleur = new TwoFactorController(twofa, auth);
  const strategie = new JwtStrategy(
    {
      get: (k: string, d?: unknown) => (k === 'JWT_SECRET' ? 'x' : d),
    } as never,
    prisma as never,
  );
  /** Ce que les gardes voient du dernier jeton émis. */
  const dernier = () => strategie.validate(jetons[jetons.length - 1] as never);
  return { compte, sessions, auth, twofa, controleur, dernier };
}

async function erreur(p: Promise<unknown>) {
  const e = await p.then(
    () => null,
    (err: HttpException) => err,
  );
  expect(e).toBeInstanceOf(HttpException);
  return { statut: e!.getStatus(), message: e!.message };
}

beforeEach(() => {
  jest.spyOn(Logger.prototype, 'warn').mockImplementation(() => undefined);
  jest.spyOn(Logger.prototype, 'log').mockImplementation(() => undefined);
  jest.useFakeTimers({ now: DEBUT, doNotFake: ['nextTick', 'setImmediate'] });
});
afterEach(() => {
  jest.useRealTimers();
  jest.restoreAllMocks();
});

const avancer = (ms: number) => jest.setSystemTime(Date.now() + ms);

describe('double authentification — preuve portée par la session', () => {
  it('un code juste à la connexion la donne, et le rafraîchissement la recopie', async () => {
    const { controleur, auth, sessions, dernier } = monter();
    const r1 = await controleur.verifyChallenge({
      challenge: TwoFactorChallengeStore.create('u1'),
      code: code(),
    });
    expect((await dernier()).mfa).toBe(true);
    expect(sessions[0].doubleAuthLe).toEqual(new Date(DEBUT));
    avancer(20 * MINUTE);
    await auth.refresh(r1.refreshToken, {});
    expect((await dernier()).mfa).toBe(true);
    expect(sessions[1].doubleAuthLe).toEqual(new Date(DEBUT));
  });

  it('elle vaut 12 heures, même prolongée ; ensuite, le code est à redonner', async () => {
    const { controleur, auth, dernier } = monter();
    let { refreshToken } = await controleur.verifyChallenge({
      challenge: TwoFactorChallengeStore.create('u1'),
      code: code(),
    });
    avancer(11 * 60 * MINUTE + 59 * MINUTE);
    ({ refreshToken } = await auth.refresh(refreshToken, {}));
    expect((await dernier()).mfa).toBe(true);
    // Le même jeton d'accès, deux minutes plus tard.
    avancer(2 * MINUTE);
    const user = await dernier();
    expect(user.mfa).toBe(false);
    expect(manqueDoubleAuth(user, true)).toBe('a_refaire');
    await auth.refresh(refreshToken, {});
    expect((await dernier()).mfa).toBe(false);
  });

  it('le launcher et une connexion Discord sans code ne la donnent jamais', async () => {
    const { auth, sessions, dernier } = monter();
    const launcher = await auth.loginWithMinecraft('jeton-mc', {});
    expect((await dernier()).mfa).toBe(false);
    await auth.refresh(launcher.refreshToken, {});
    expect((await dernier()).mfa).toBe(false);
    await auth.issueTokensForUserId('u1', {});
    expect((await dernier()).mfa).toBe(false);
    expect(sessions.map((s) => s.doubleAuthLe)).toEqual([null, null, null]);
  });

  it('une famille ouverte pour un outil ne l’emporte pas', async () => {
    const { controleur, auth, dernier } = monter();
    const { refreshToken } = await controleur.verifyChallenge({
      challenge: TwoFactorChallengeStore.create('u1'),
      code: code(),
    });
    await auth.refresh(refreshToken, {}, { nouvelleFamille: true });
    expect((await dernier()).mfa).toBe(false);
  });

  it('l’activer ne la donne pas à la session en cours ; la désactiver la retire partout', async () => {
    const { auth, controleur, compte, sessions, dernier } = monter({
      active: false,
    });
    const { refreshToken } = await auth.issueTokensForUserId('u1', {});
    const user = (await dernier()) as RequestUser;
    const { secret } = await controleur.enroll(user);
    await controleur.confirm(user, { code: code(secret) });
    expect(compte.twoFactorEnabled).toBe(true);
    await auth.refresh(refreshToken, {});
    expect((await dernier()).mfa).toBe(false);

    avancer(PAS_MS);
    await controleur.verifyChallenge({
      challenge: TwoFactorChallengeStore.create('u1'),
      code: code(secret),
    });
    expect((await dernier()).mfa).toBe(true);
    avancer(PAS_MS);
    await controleur.disable(user, { code: code(secret) });
    expect(compte.twoFactorEnabled).toBe(false);
    expect(sessions.every((s) => s.doubleAuthLe === null)).toBe(true);
    // Réactivée dans la même demi-minute : un secret neuf, un code jamais servi.
    const neuf = await controleur.enroll(user);
    await controleur.confirm(user, { code: code(neuf.secret) });
    expect(compte.twoFactorEnabled).toBe(true);
  });

  it('dit ce qui manque : à activer, ou à refaire', () => {
    const u = (mfa?: boolean) => ({
      sub: 'u1',
      uuid: 'x',
      role: Role.OWNER,
      mfa,
    });
    expect(manqueDoubleAuth(u(true), true)).toBeNull();
    expect(manqueDoubleAuth(u(false), true)).toBe('a_refaire');
    expect(manqueDoubleAuth(u(), true)).toBe('a_refaire');
    expect(manqueDoubleAuth(u(true), false)).toBe('a_activer');
    expect(refusDoubleAuth('a_refaire').getResponse()).toMatchObject({
      statusCode: 403,
      code: 'DOUBLE_AUTH_REQUISE',
      raison: 'a_refaire',
    });
  });
});

describe('double authentification — essais du code', () => {
  it('cinq codes par défi, puis retour à la connexion, même avec le bon code', async () => {
    const { controleur } = monter();
    const challenge = TwoFactorChallengeStore.create('u1');
    for (let i = 1; i < ESSAIS_PAR_DEFI; i++) {
      expect(
        await erreur(
          controleur.verifyChallenge({ challenge, code: fauxCode() }),
        ),
      ).toEqual({ statut: 400, message: 'Code invalide.' });
    }
    expect(
      await erreur(controleur.verifyChallenge({ challenge, code: fauxCode() })),
    ).toEqual({
      statut: 400,
      message: 'Trop de codes faux : reconnecte-toi avec Discord.',
    });
    expect(
      (await erreur(controleur.verifyChallenge({ challenge, code: code() })))
        .message,
    ).toBe('Connexion expirée : reconnecte-toi avec Discord.');
  });

  it('un code faux ne prolonge pas le défi', async () => {
    const { controleur } = monter();
    const challenge = TwoFactorChallengeStore.create('u1');
    avancer(4 * MINUTE);
    await erreur(controleur.verifyChallenge({ challenge, code: fauxCode() }));
    avancer(MINUTE + 1);
    expect(
      (await erreur(controleur.verifyChallenge({ challenge, code: code() })))
        .message,
    ).toContain('Connexion expirée');
  });

  it('dix codes par compte et par quart d’heure, quels que soient le défi et la route', async () => {
    const { controleur } = monter();
    const user = { sub: 'u1', uuid: 'x', role: Role.ADMIN };
    const essayer = (c: string) =>
      controleur.verifyChallenge({
        challenge: TwoFactorChallengeStore.create('u1'),
        code: c,
      });
    for (let i = 0; i < ESSAIS_PAR_COMPTE; i++) {
      const p =
        i % 2
          ? essayer(fauxCode())
          : controleur.disable(user, { code: fauxCode() });
      expect((await erreur(p)).statut).toBe(400);
    }
    const plein = await erreur(essayer(code()));
    expect(plein).toEqual({
      statut: 429,
      message: 'Trop de codes essayés : réessaie dans 2 min.',
    });
    expect(
      (await erreur(controleur.disable(user, { code: code() }))).statut,
    ).toBe(429);
    avancer(2 * MINUTE);
    await expect(essayer(code())).resolves.toMatchObject({
      accessToken: expect.any(String) as string,
    });
  });

  it('13 heures d’essais : au plus un code par minute et demie est jugé', async () => {
    const { controleur, twofa } = monter();
    const juger = jest.spyOn(twofa as never, 'pasDuCode' as never);
    for (let t = 0; t < 13 * 60; t++) {
      await erreur(
        controleur.verifyChallenge({
          challenge: TwoFactorChallengeStore.create('u1'),
          code: fauxCode(),
        }),
      );
      avancer(MINUTE);
    }
    expect(juger.mock.calls.length).toBeLessThanOrEqual(10 + 13 * 40);
  });

  it('un code ne sert qu’une fois, même en deux requêtes simultanées', async () => {
    const { controleur } = monter();
    const c = code();
    const essayer = (valeur: string) =>
      controleur.verifyChallenge({
        challenge: TwoFactorChallengeStore.create('u1'),
        code: valeur,
      });
    const deux = await Promise.allSettled([essayer(c), essayer(c)]);
    expect(deux.map((d) => d.status).sort()).toEqual(['fulfilled', 'rejected']);
    avancer(PAS_MS); // toujours dans la tolérance d'un pas
    expect((await erreur(essayer(c))).message).toBe(
      'Ce code a déjà servi : attends le suivant.',
    );
    await expect(essayer(code())).resolves.toBeDefined();
  });
});
