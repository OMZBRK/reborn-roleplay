import { ConfigService } from '@nestjs/config';
import { JwtModule } from '@nestjs/jwt';
import { PassportModule } from '@nestjs/passport';
import type { NestExpressApplication } from '@nestjs/platform-express';
import { Logger } from '@nestjs/common';
import { Test } from '@nestjs/testing';
import { Role } from '@prisma/client';
import * as OTPAuth from 'otpauth';
import request from 'supertest';
import { AuditService } from '../audit/audit.service';
import { RebornValidationPipe } from '../common/pipes/validation.pipe';
import { DiscordController } from '../discord/discord.controller';
import { DiscordService, ETATS_MAX } from '../discord/discord.service';
import { PrismaService } from '../prisma/prisma.service';
import { LoginAnomalyService } from '../security/login-anomaly.service';
import { AuthController } from './auth.controller';
import { AuthService } from './auth.service';
import { CONNEXIONS_PAR_MINUTE, protegerConnexions } from './debit-connexion';
import { JwtStrategy } from './jwt.strategy';
import { MojangService } from './mojang.service';
import { TwoFactorController } from './twofa.controller';
import { TwoFactorService } from './twofa.service';

// Connexion et session de bout en bout (PANEL_V3 §6.4) : vrais contrôleurs,
// gardes, jetons et services ; base en mémoire, Mojang et Discord simulés.

const MINUTE = 60_000;
const IP = '203.0.113.7';
const DISCORD_DU_PIRATE = 'discord-pirate';

type Ligne = Record<string, unknown>;

/** Juste ce que ces services demandent à Prisma : égalité, `gt`, `not`, `OR`. */
function correspond(l: Ligne, where: Ligne): boolean {
  return Object.entries(where).every(([k, v]) => {
    if (k === 'OR') return (v as Ligne[]).some((w) => correspond(l, w));
    if (v !== null && typeof v === 'object') {
      const f = v as { gt?: Date; not?: unknown };
      if (f.gt) return l[k] instanceof Date && l[k] > f.gt;
      return l[k] !== f.not;
    }
    return l[k] === v;
  });
}

function table(lignes: Ligne[], completer: (l: Ligne) => Ligne = (l) => l) {
  const trouver = ({ where }: { where: Ligne }) => {
    const l = lignes.find((x) => correspond(x, where));
    return Promise.resolve(l ? completer({ ...l }) : null);
  };
  return {
    findUnique: trouver,
    findFirst: trouver,
    create: ({ data }: { data: Ligne }) => {
      lignes.push({ revokedAt: null, ...data });
      return Promise.resolve(data);
    },
    update: ({ where, data }: { where: Ligne; data: Ligne }) =>
      Promise.resolve(
        Object.assign(lignes.find((l) => correspond(l, where))!, data),
      ),
    updateMany: ({ where, data }: { where: Ligne; data: Ligne }) => {
      const n = lignes.filter((l) => correspond(l, where));
      n.forEach((l) => Object.assign(l, data));
      return Promise.resolve({ count: n.length });
    },
  };
}

const codeDe = (secret: string) =>
  new OTPAuth.TOTP({
    secret: OTPAuth.Secret.fromBase32(secret),
    algorithm: 'SHA1',
    digits: 6,
    period: 30,
  }).generate({ timestamp: Date.now() });

let app: NestExpressApplication;
let comptes: Ligne[];
let sessions: Ligne[];
let discord: DiscordService;
/** Identité rendue par Discord à la prochaine autorisation. */
let identite: string;
const audit = { log: jest.fn().mockResolvedValue(undefined) };
const anomalie = { check: jest.fn().mockResolvedValue(undefined) };

const compte = (role: Role, discordUserId: string | null): Ligne => ({
  id: 'u1',
  minecraftUuid: 'uuid',
  minecraftUsername: 'Membre',
  role,
  banned: false,
  twoFactorEnabled: false,
  twoFactorSecret: null,
  discordUserId,
  discordUsername: discordUserId && `nom-${discordUserId}`,
  discordLinkedAt: discordUserId && new Date(),
});

const http = () => request(app.getHttpServer());
const porteur = (t: string) => ({ Authorization: `Bearer ${t}` });
const avancer = (ms: number) => jest.setSystemTime(Date.now() + ms);
const actions = () =>
  audit.log.mock.calls.map(([e]: [{ action: string }]) => e.action);

interface Jetons {
  accessToken: string;
  refreshToken: string;
}

async function launcher(): Promise<Jetons> {
  const r = await http()
    .post('/v1/auth/login')
    .send({ mcAccessToken: 'x'.repeat(50) })
    .expect(200);
  return r.body as Jetons;
}

/** Connexion au panel par Discord : jetons, ou défi si un code est demandé. */
async function panel(): Promise<Record<string, string>> {
  const depart = await http().get('/v1/auth/discord/staff/start').expect(302);
  const state = new URL(depart.headers.location).searchParams.get('state')!;
  const retour = await http()
    .get('/v1/auth/discord/staff/callback')
    .query({ code: 'c', state })
    .expect(302);
  const hash = new URL(retour.headers.location).hash.slice(1);
  return Object.fromEntries(new URLSearchParams(hash));
}

async function activer(access: string): Promise<string> {
  const r = await http()
    .post('/v1/auth/2fa/enroll')
    .set(porteur(access))
    .expect(200);
  const { secret } = r.body as { secret: string };
  await http()
    .post('/v1/auth/2fa/confirm')
    .set(porteur(access))
    .send({ code: codeDe(secret) })
    .expect(204);
  avancer(MINUTE); // le code suivant
  return secret;
}

async function panelAvecCode(secret: string): Promise<Jetons> {
  const { challenge } = await panel();
  const r = await http()
    .post('/v1/auth/2fa/verify')
    .set('X-Forwarded-For', IP)
    .set('User-Agent', 'Navigateur')
    .send({ challenge, code: codeDe(secret) })
    .expect(200);
  return r.body as Jetons;
}

/** Ce que la console et les fichiers voient de ce jeton. */
async function preuve(access: string): Promise<boolean> {
  const payload = JSON.parse(
    Buffer.from(access.split('.')[1], 'base64url').toString(),
  ) as never;
  return (await app.get(JwtStrategy).validate(payload)).mfa;
}

async function lier(access: string, code?: string) {
  const depart = await http()
    .get('/v1/auth/discord/start')
    .set({ ...porteur(access), ...(code && { 'X-Reborn-Code': code }) });
  if (depart.status !== 200) return depart;
  const { state } = depart.body as { state: string };
  return http().get('/v1/auth/discord/callback').query({ code: 'c', state });
}

async function monter(role: Role, discordUserId: string | null = 'd1') {
  comptes = [compte(role, discordUserId)];
  sessions = [];
  identite = 'd1';
  const prisma = {
    user: table(comptes),
    session: table(sessions, (s) => ({
      ...s,
      user: comptes.find((c) => c.id === s.userId),
    })),
    $transaction: (l: Promise<unknown>[]) => Promise.all(l),
  };
  const module = await Test.createTestingModule({
    imports: [
      PassportModule,
      JwtModule.register({
        secret: 'secret-d-essai',
        signOptions: { issuer: 'reborn-rp', audience: 'reborn-launcher' },
      }),
    ],
    controllers: [AuthController, TwoFactorController, DiscordController],
    providers: [
      AuthService,
      TwoFactorService,
      DiscordService,
      JwtStrategy,
      {
        provide: ConfigService,
        useValue: {
          get: (k: string, d?: unknown) =>
            k === 'JWT_SECRET' ? 'secret-d-essai' : d,
        },
      },
      { provide: PrismaService, useValue: prisma },
      { provide: AuditService, useValue: audit },
      { provide: LoginAnomalyService, useValue: anomalie },
      {
        provide: MojangService,
        useValue: {
          fetchProfile: () => Promise.resolve({ id: 'uuid', name: 'Membre' }),
        },
      },
    ],
  }).compile();
  app = module.createNestApplication<NestExpressApplication>();
  protegerConnexions(app);
  app.setGlobalPrefix('v1');
  app.useGlobalPipes(new RebornValidationPipe());
  await app.init();
  discord = app.get(DiscordService);
}

const ENV = {
  DISCORD_CLIENT_ID: 'id',
  DISCORD_CLIENT_SECRET: 'x',
  DISCORD_REDIRECT_URI: 'http://localhost/lien',
  DISCORD_STAFF_REDIRECT_URI: 'http://localhost/staff',
};
const avant = { ...process.env };

beforeEach(() => {
  Object.assign(process.env, ENV);
  delete process.env.LAUNCHER_BETA_GATE;
  jest.clearAllMocks();
  jest.spyOn(Logger.prototype, 'warn').mockImplementation(() => undefined);
  jest.spyOn(Logger.prototype, 'log').mockImplementation(() => undefined);
  jest.spyOn(global, 'fetch').mockImplementation(() =>
    Promise.resolve({
      ok: true,
      json: () =>
        Promise.resolve({
          access_token: 'a',
          id: identite,
          username: `nom-${identite}`,
        }),
    } as Response),
  );
  jest.useFakeTimers({
    now: new Date('2026-12-25T12:00:00Z'),
    doNotFake: [
      'nextTick',
      'setImmediate',
      'clearImmediate',
      'setTimeout',
      'clearTimeout',
      'setInterval',
      'clearInterval',
      'queueMicrotask',
      'hrtime',
      'performance',
    ],
  });
});
afterEach(async () => {
  await app.close();
  jest.useRealTimers();
  jest.restoreAllMocks();
  process.env = { ...avant };
});

describe('activer la double authentification', () => {
  it('première fois : connexion au panel, activation, puis un code ouvre la console', async () => {
    await monter(Role.ADMIN);
    const { access } = await panel();
    const secret = await activer(access);
    expect(comptes[0].twoFactorEnabled).toBe(true);
    expect(await preuve(access)).toBe(false);
    const { accessToken } = await panelAvecCode(secret);
    expect(await preuve(accessToken)).toBe(true);
    expect(actions()).toEqual(['player.2fa.enable']);
    expect(JSON.stringify(audit.log.mock.calls)).not.toContain(secret);
  });

  it('refusée au jeton du launcher, à une session prolongée, et après 10 minutes', async () => {
    await monter(Role.ADMIN);
    const enroler = (t: string) =>
      http().post('/v1/auth/2fa/enroll').set(porteur(t));
    const refus = await enroler((await launcher()).accessToken).expect(403);
    expect(refus.body).toMatchObject({
      code: 'CONNEXION_RECENTE_REQUISE',
      message: expect.stringContaining('reconnecte-toi') as string,
    });
    const { access, refresh } = await panel();
    const prolongee = await http()
      .post('/v1/auth/refresh')
      .send({ refreshToken: refresh })
      .expect(200);
    await enroler((prolongee.body as Jetons).accessToken).expect(403);
    avancer(9 * MINUTE);
    await enroler(access).expect(200);
    avancer(MINUTE);
    await enroler(access).expect(403);
  });

  it('seule la session qui a demandé le secret peut le confirmer', async () => {
    await monter(Role.ADMIN);
    const { access } = await panel();
    const r = await http().post('/v1/auth/2fa/enroll').set(porteur(access));
    const { secret } = r.body as { secret: string };
    await http()
      .post('/v1/auth/2fa/confirm')
      .set(porteur((await launcher()).accessToken))
      .send({ code: codeDe(secret) })
      .expect(400);
    expect(comptes[0].twoFactorEnabled).toBe(false);
  });

  it('la couper laisse une trace', async () => {
    await monter(Role.ADMIN);
    const { access } = await panel();
    const secret = await activer(access);
    await http()
      .post('/v1/auth/2fa/disable')
      .set(porteur(access))
      .send({ code: codeDe(secret) })
      .expect(204);
    expect(actions()).toEqual(['player.2fa.enable', 'player.2fa.disable']);
  });
});

describe('se déconnecter', () => {
  it('ferme cette session, ses copies prolongées, et la console tout de suite', async () => {
    await monter(Role.ADMIN);
    const secret = await activer((await panel()).access);
    const autre = await panelAvecCode(secret);
    avancer(MINUTE);
    const s = await panelAvecCode(secret);
    expect(await preuve(s.accessToken)).toBe(true);
    // Une copie du jeton, déjà prolongée ailleurs.
    const copie = await http()
      .post('/v1/auth/refresh')
      .send({ refreshToken: s.refreshToken })
      .expect(200);
    // Le jeton d'accès n'est pas nécessaire : il peut être échu.
    await http()
      .post('/v1/auth/logout')
      .send({ refreshToken: s.refreshToken })
      .expect(204);
    expect(await preuve(s.accessToken)).toBe(false);
    expect(await preuve((copie.body as Jetons).accessToken)).toBe(false);
    await http()
      .post('/v1/auth/refresh')
      .send({ refreshToken: (copie.body as Jetons).refreshToken })
      .expect(401);
    expect(await preuve(autre.accessToken)).toBe(true);
  });

  it('du launcher, sans jeton de prolongation : sa famille seulement, l’uploader et le panel restent', async () => {
    await monter(Role.ADMIN);
    await panel();
    const { accessToken, refreshToken } = await launcher();
    // L'uploader ouvre sa propre famille depuis le jeton du launcher.
    const uploader = await http()
      .post('/v1/auth/refresh')
      .send({ refreshToken, nouvelleFamille: true })
      .expect(200);
    await http().post('/v1/auth/logout').expect(401);
    await http().post('/v1/auth/logout').set(porteur(accessToken)).expect(204);
    expect(sessions).toHaveLength(3);
    expect(sessions.filter((s) => s.revokedAt)).toHaveLength(1);
    await http().post('/v1/auth/refresh').send({ refreshToken }).expect(401);
    await http()
      .post('/v1/auth/refresh')
      .send({ refreshToken: (uploader.body as Jetons).refreshToken })
      .expect(200);
  });
});

describe('Discord lié', () => {
  it('équipe sans double authentification : ni remplacer ni délier, un administrateur s’en charge', async () => {
    await monter(Role.ADMIN);
    const { accessToken } = await launcher();
    identite = DISCORD_DU_PIRATE;
    const refus = await lier(accessToken);
    expect(refus.status).toBe(403);
    expect((refus.body as { message: string }).message).toContain(
      'administrateur',
    );
    await http()
      .delete('/v1/auth/discord/unlink')
      .set(porteur(accessToken))
      .expect(403);
    expect(comptes[0].discordUserId).toBe('d1');
    expect(actions()).toEqual([]);
  });

  it('équipe avec double authentification : le code le permet', async () => {
    await monter(Role.MODERATOR);
    const secret = await activer((await panel()).access);
    const { accessToken } = await launcher();
    identite = 'd2';
    expect((await lier(accessToken)).status).toBe(403);
    expect((await lier(accessToken, '12345')).status).toBe(400);
    expect((await lier(accessToken, codeDe(secret))).status).toBe(200);
    expect(comptes[0].discordUserId).toBe('d2');
    avancer(MINUTE);
    await http()
      .delete('/v1/auth/discord/unlink')
      .set({ ...porteur(accessToken), 'X-Reborn-Code': codeDe(secret) })
      .expect(204);
    expect(comptes[0].discordUserId).toBeNull();
    expect(actions().slice(1)).toEqual([
      'player.discord.link',
      'player.discord.unlink',
    ]);
    expect(audit.log.mock.calls[1]).toEqual([
      expect.objectContaining({
        targetUserId: 'u1',
        metadata: { avant: 'nom-d1', apres: 'nom-d2' },
      }),
    ]);
  });

  it('demande partie avant l’entrée dans l’équipe : jugée au retour de Discord', async () => {
    await monter(Role.PLAYER);
    const { accessToken } = await launcher();
    const depart = await http()
      .get('/v1/auth/discord/start')
      .set(porteur(accessToken))
      .expect(200);
    comptes[0].role = Role.HELPER;
    identite = DISCORD_DU_PIRATE;
    await http()
      .get('/v1/auth/discord/callback')
      .query({ code: 'c', state: (depart.body as { state: string }).state })
      .expect(400);
    expect(comptes[0].discordUserId).toBe('d1');
  });

  it('un joueur change librement, et l’équipe lie librement son premier Discord', async () => {
    await monter(Role.PLAYER);
    const joueur = (await launcher()).accessToken;
    identite = 'd2';
    expect((await lier(joueur)).status).toBe(200);
    await http()
      .delete('/v1/auth/discord/unlink')
      .set(porteur(joueur))
      .expect(204);
    comptes[0].role = Role.HELPER;
    expect((await lier(joueur)).status).toBe(200);
    expect(comptes[0].discordUserId).toBe('d2');
  });

  it('page de retour : rien de l’adresse n’y est recopié, et aucun script ne s’y charge', async () => {
    await monter(Role.PLAYER);
    const piege = '<script>alert(1)</script>';
    const r = await http()
      .get('/v1/auth/discord/callback')
      .query({ error: piege, error_description: piege })
      .expect(400);
    expect(r.text).not.toContain('alert(1)');
    expect(r.headers['content-security-policy']).toContain(
      "default-src 'none'",
    );
    jest.spyOn(discord, 'completeLinkFlow').mockRejectedValue(new Error(piege));
    const e = await http()
      .get('/v1/auth/discord/callback')
      .query({ code: 'c', state: 's' })
      .expect(400);
    expect(e.text).toContain('&lt;script&gt;');
    expect(e.text).not.toContain(piege);
  });
});

describe('adresses et débit', () => {
  it('la connexion par code transmet l’adresse réelle et le navigateur', async () => {
    await monter(Role.ADMIN);
    const secret = await activer((await panel()).access);
    await panelAvecCode(secret);
    expect(anomalie.check).toHaveBeenLastCalledWith('u1', IP, 'Navigateur');
    // Écrite par la connexion elle-même : la recherche du pays peut être éteinte.
    expect(comptes[0].lastKnownIp).toBe(IP);
    expect(sessions[sessions.length - 1]).toMatchObject({
      ipAddress: IP,
      userAgent: 'Navigateur',
    });
  });

  it('limite /v1/auth/* par adresse vue par le proxy, jamais le profil', async () => {
    await monter(Role.ADMIN);
    const appeler = (xff: string, chemin = 'discord/staff/start') =>
      http().get(`/v1/auth/${chemin}`).set('X-Forwarded-For', xff);
    // L'adresse que la personne écrit elle-même ne compte pas : celle de Caddy est la dernière.
    for (let i = 0; i < CONNEXIONS_PAR_MINUTE; i++) {
      await appeler(`198.51.100.${i}, ${IP}`).expect(302);
    }
    const plein = await appeler(IP).expect(429);
    expect(plein.headers['retry-after']).toBe('1');
    await appeler(IP, 'me').expect(401);
    await appeler('203.0.113.8').expect(302);
    await appeler('172.18.0.4').expect(302);
    avancer(2_000);
    await appeler(IP).expect(302);
  });

  it('connexions en attente plafonnées : la plus ancienne laisse sa place', async () => {
    await monter(Role.ADMIN);
    const attente = (discord as unknown as { states: Map<string, unknown> })
      .states;
    const { state } = discord.startStaffLogin();
    for (let i = 0; i < ETATS_MAX; i++) discord.startStaffLogin();
    expect(attente.size).toBe(ETATS_MAX);
    expect(attente.has(state)).toBe(false);
    avancer(5 * MINUTE + 1);
    discord.startStaffLogin();
    expect(attente.size).toBe(1);
  });
});
