import {
  type ExecutionContext,
  type INestApplication,
  Logger,
} from '@nestjs/common';
import { Test } from '@nestjs/testing';
import { Role } from '@prisma/client';
import { json } from 'express';
import { createHmac, randomUUID } from 'node:crypto';
import request from 'supertest';
import type { App } from 'supertest/types';
import { AuditService } from '../audit/audit.service';
import type { RequestUser } from '../auth/current-user.decorator';
import { JwtAuthGuard } from '../auth/jwt-auth.guard';
import { RebornValidationPipe } from '../common/pipes/validation.pipe';
import { GameSignatureService } from '../game/game-signature.service';
import { JournalServeurs } from '../pont/pont.journal';
import { PontService } from '../pont/pont.service';
import { PrismaService } from '../prisma/prisma.service';
import { ConsoleJeuController } from './console-jeu.controller';
import { ConsolePanelController } from './console-panel.controller';
import { ConsoleService } from './console.service';

// Contrat bout à bout, par HTTP : ce que RebornConsole envoie et vérifie, ce
// que la page Console appelle. Service, garde de signature et garde de grade
// réels ; seuls le jeton du panel, la base et le journal sont simulés.

const SECRET = 'secret-du-serveur-dev-32-caracteres-mini';
const CHEMIN = '/v1/game/console/echange';
const SESSION = randomUUID();

const VIDE = {
  protocole: 1,
  session: SESSION,
  etat: { tps: 19.98, joueurs: 12, joueursMax: 60, version: 'Purpur 26.3' },
  lignes: [] as object[],
  resultats: [] as object[],
};

describe('Console (HTTP)', () => {
  let app: INestApplication<App>;
  let user: RequestUser;
  const log = jest.fn().mockResolvedValue(undefined);

  beforeAll(async () => {
    jest.spyOn(Logger.prototype, 'log').mockImplementation(() => undefined);
    jest.spyOn(Logger.prototype, 'warn').mockImplementation(() => undefined);
    const prisma = {
      gameRequestNonce: { create: jest.fn().mockResolvedValue({}) },
      user: {
        findUnique: jest.fn().mockResolvedValue({
          twoFactorEnabled: true,
          minecraftUsername: 'Léa',
        }),
      },
      auditLog: { findMany: jest.fn().mockResolvedValue([]) },
    };
    const config = {
      get: (k: string) =>
        k === 'REBORN_GAME_SECRETS' ? `dev:${SECRET}` : undefined,
    };
    const moduleRef = await Test.createTestingModule({
      controllers: [ConsoleJeuController, ConsolePanelController],
      providers: [
        ConsoleService,
        JournalServeurs,
        PontService,
        { provide: PrismaService, useValue: prisma },
        { provide: AuditService, useValue: { log, logStrict: log } },
        {
          provide: GameSignatureService,
          useValue: new GameSignatureService(config as never, prisma as never),
        },
      ],
    })
      .overrideGuard(JwtAuthGuard)
      .useValue({
        canActivate: (ctx: ExecutionContext) => {
          ctx.switchToHttp().getRequest<{ user: RequestUser }>().user = user;
          return true;
        },
      })
      .compile();
    app = moduleRef.createNestApplication<INestApplication<App>>({
      bodyParser: false,
    });
    app.use(
      json({
        verify: (req, _res, buf) => {
          (req as { rawBody?: Buffer }).rawBody = Buffer.from(buf);
        },
      }),
    );
    app.setGlobalPrefix('v1');
    app.useGlobalPipes(new RebornValidationPipe());
    await app.init();
  });

  afterAll(async () => {
    await app.close();
    jest.restoreAllMocks();
  });

  beforeEach(() => {
    user = {
      sub: randomUUID(),
      uuid: 'x',
      role: Role.MODERATOR,
      mfa: true,
    };
  });

  /** Échange signé à partir du contrat écrit, comme côté Java ; corps de la réponse en octets. */
  async function echanger(contenu: object, secret = SECRET) {
    const corps = JSON.stringify(contenu);
    const ts = String(Math.floor(Date.now() / 1000));
    const nonce = randomUUID();
    const res = await request(app.getHttpServer())
      .post(CHEMIN)
      .set({
        'X-Reborn-Server': 'dev',
        'X-Reborn-Timestamp': ts,
        'X-Reborn-Nonce': nonce,
        'X-Reborn-Signature': createHmac('sha256', secret)
          .update(
            `REBORN-GAME-V1\nPOST\n${CHEMIN}\ndev\n${ts}\n${nonce}\n${corps}`,
            'utf8',
          )
          .digest('hex'),
        'Content-Type': 'application/json; charset=utf-8',
      })
      .buffer(true)
      .parse((r, fini) => {
        const morceaux: Buffer[] = [];
        r.on('data', (m: Buffer) => morceaux.push(m));
        r.on('end', () => fini(null, Buffer.concat(morceaux)));
      })
      .send(corps);
    const octets = res.body as Buffer;
    return {
      statut: res.status,
      signature: res.headers['x-reborn-response-signature'],
      attendue: createHmac('sha256', secret)
        .update(`REBORN-REPONSE-V1\n${nonce}\n`, 'utf8')
        .update(octets)
        .digest('hex'),
      type: res.headers['content-type'],
      json: JSON.parse(octets.toString('utf8')) as Record<string, unknown>,
    };
  }

  const panel = () => request(app.getHttpServer());

  it('échange : 200, forme du contrat, signature sur les octets reçus (accents compris)', async () => {
    const vide = await echanger(VIDE);
    expect(vide).toMatchObject({
      statut: 200,
      type: 'application/json; charset=utf-8',
      json: {
        commandes: [],
        maintenant: expect.any(Number) as number,
        ecoute: false,
        depuis: 0,
        prochainMs: 5000,
        // Proposé même à un plugin qui ne le connaît pas : il l'ignore.
        pont: { version: 1, suivis: [], ordres: [] },
      },
    });
    expect(vide.signature).toBe(vide.attendue);

    const envoi = await panel()
      .post('/v1/admin/console/dev/commandes')
      .send({ commande: '/say Énoncé : « 3 € »' })
      .expect(201);
    const { id } = envoi.body as { id: string };
    const avec = await echanger(VIDE);
    expect(avec.signature).toBe(avec.attendue);
    expect(avec.json.commandes).toEqual([
      {
        id,
        commande: 'say Énoncé : « 3 € »',
        acteur: 'Léa',
        proprietaire: false,
        expireA: expect.any(Number) as number,
      },
    ]);
    const fini = await echanger({
      ...VIDE,
      resultats: [{ id, etat: 'faite' }],
    });
    expect(fini.json.commandes).toEqual([]);
    expect(log).toHaveBeenLastCalledWith(
      expect.objectContaining({
        action: 'console.issue',
        metadata: expect.objectContaining({ id, issue: 'faite' }) as object,
      }),
    );
  });

  it('échange mal signé : 401, sans signature de réponse', async () => {
    const res = await echanger(
      VIDE,
      'un-autre-secret-de-plus-de-32-caracteres',
    );
    expect(res.statut).toBe(401);
    expect(res.signature).toBeUndefined();
  });

  it('enveloppe hors contrat : 400', async () => {
    for (const faux of [
      { protocole: 2 },
      { session: 'x' },
      { etat: null },
      { lignes: Array.from({ length: 201 }, (_, n) => ({ n, texte: '' })) },
      { lignes: ['texte'] },
      { resultats: undefined },
    ]) {
      expect((await echanger({ ...VIDE, ...faux })).statut).toBe(400);
    }
  });

  it('pont illisible : ignoré, les lignes de l’échange sont gardées', async () => {
    const session = randomUUID();
    const n = 1;
    for (const pont of [
      null,
      'x',
      { version: 7 },
      { version: 1, modules: 3 },
    ]) {
      const res = await echanger({
        ...VIDE,
        session,
        lignes: [{ n, t: 1, niveau: 'INFO', texte: 'gardée' }],
        pont,
      });
      expect(res).toMatchObject({ statut: 200, json: { depuis: 1 } });
    }
  });

  it('page : regarder déclenche l’écoute, puis les lignes arrivent', async () => {
    await panel().get('/v1/admin/console/dev/lignes').expect(200);
    const texte = 'x'.repeat(50);
    const res = await echanger({
      ...VIDE,
      lignes: [1, 2, 3].map((n) => ({ n, t: n, niveau: 'INFO', texte })),
    });
    expect(res.json).toMatchObject({ ecoute: true, depuis: 3 });
    const lu = await panel()
      .get(`/v1/admin/console/dev/lignes?apres=2&session=${SESSION}`)
      .expect(200)
      .expect('Cache-Control', 'no-store');
    expect(lu.body).toMatchObject({
      session: SESSION,
      enLigne: true,
      etat: { tps: 19.98, joueurs: 12, version: 'Purpur 26.3' },
      lignes: [{ n: 3, t: 3, niveau: 'INFO', source: '', texte }],
    });
    await panel()
      .get('/v1/admin/console/dev/lignes?apres=-1&session=x')
      .expect(400);
  });

  it('grades : sans la capacité 403, serveur d’un autre grade 404', async () => {
    user.role = Role.HELPER;
    await panel().get('/v1/admin/console').expect(403);
    await panel().get('/v1/admin/console/dev/lignes').expect(403);
    await panel()
      .post('/v1/admin/console/dev/commandes')
      .send({ commande: 'list' })
      .expect(403);
    user.role = Role.BUILDER;
    await panel()
      .get('/v1/admin/console')
      .expect(200, { peutExecuter: true, raison: null, serveurs: [] });
    await panel().get('/v1/admin/console/dev/lignes').expect(404);
    await panel().get('/v1/admin/console/dev/commandes').expect(404);
    await panel()
      .post('/v1/admin/console/dev/commandes')
      .send({ commande: 'list' })
      .expect(404);
  });

  it('session sans code : la page le sait, l’envoi répond 403 avec la raison', async () => {
    user.mfa = false;
    const etat = await panel().get('/v1/admin/console').expect(200);
    expect(etat.body).toMatchObject({
      peutExecuter: false,
      raison: 'a_refaire',
    });
    const res = await panel()
      .post('/v1/admin/console/dev/commandes')
      .send({ commande: 'list' })
      .expect(403);
    expect(res.body).toEqual({
      statusCode: 403,
      error: 'Forbidden',
      code: 'DOUBLE_AUTH_REQUISE',
      raison: 'a_refaire',
      message: 'Déconnecte-toi, puis reconnecte-toi au panel avec ton code.',
    });
  });

  it('envoi : corps contrôlé, sensible à confirmer, historique', async () => {
    const envoi = (corps: object) =>
      panel().post('/v1/admin/console/dev/commandes').send(corps);
    await envoi({}).expect(400);
    await envoi({ commande: 'list', serveur: 'prod' }).expect(400);
    await envoi({ commande: 'op x' }).expect(403);
    const res = await envoi({ commande: 'kick @a' }).expect(409);
    expect(res.body).toMatchObject({ code: 'CONFIRMATION_REQUISE' });
    await envoi({ commande: 'kick @a', confirme: true }).expect(201);
    await panel()
      .get('/v1/admin/console/dev/commandes?limite=10')
      .expect(200, { commandes: [] });
    await panel().get('/v1/admin/console/dev/commandes?limite=500').expect(400);
  });
});
