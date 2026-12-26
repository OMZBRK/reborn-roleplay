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
import { AuditService, type LogInput } from '../audit/audit.service';
import type { RequestUser } from '../auth/current-user.decorator';
import { JwtAuthGuard } from '../auth/jwt-auth.guard';
import { RebornValidationPipe } from '../common/pipes/validation.pipe';
import { ConsoleJeuController } from '../console/console-jeu.controller';
import { ConsoleService } from '../console/console.service';
import { GameSignatureService } from '../game/game-signature.service';
import type { ReponsePont } from '../pont/pont.echange';
import { JournalServeurs } from '../pont/pont.journal';
import { PontService } from '../pont/pont.service';
import { PrismaService } from '../prisma/prisma.service';
import { CreaturesController } from './creatures.controller';
import { CreaturesService } from './creatures.service';

// Contrat bout à bout, par HTTP : l'échange signé de RebornConsole d'un côté,
// les routes de la page Créatures de l'autre (CREATURES.md §4 et §5). Seuls le
// jeton du panel, la base et l'écriture du journal sont simulés.

const SECRET = 'secret-du-serveur-dev-32-caracteres-mini';
const CHEMIN = '/v1/game/console/echange';
const JOUEUR = '7c1f0a52-3d0b-4c8e-9f0e-6a1f2b3c4d5e';

const APPARITION = {
  espece: 'sanglier',
  quantite: 1,
  habitat: 'surface',
  groupeMin: 1,
  groupeMax: 3,
  repeuplementMin: 10,
};
const ZONE = {
  nom: 'Village',
  monde: 'world',
  x1: -200,
  z1: -200,
  x2: 200,
  z2: 200,
};
const espece = (id: string, nom: string, pluriel: string) => ({
  id,
  nom,
  pluriel,
  feminin: false,
  caractere: 'neutre',
  vie: 40,
  degats: 8,
  probleme: null as string | null,
});

const ETAT = {
  pause: true,
  versionRegles: 12,
  presentes: { auto: 14, staff: 3 },
  especes: [{ id: 'sanglier', auto: 10, staff: 0 }],
  joueurs: [{ uuid: JOUEUR, pseudo: 'Hinata', monde: 'world', autour: 2 }],
  alerte: null,
};
const DETAIL = {
  regles: {
    version: 12,
    modifieA: 1798286000000,
    modifiePar: 'Lea',
    plafonds: { joueur: 6, serveur: 60 },
    mondes: ['world'],
    zonesInterdites: [ZONE],
    groupes: [{ id: 'forets', apparitions: [APPARITION] }],
  },
  catalogue: {
    especes: [
      espece('sanglier', 'Sanglier', 'Sangliers'),
      espece('loup_blanc', 'Loup blanc', 'Loups blancs'),
      {
        ...espece('ours', 'Ours', 'Ours'),
        probleme: 'Fichier ours.yml illisible.',
      },
    ],
    groupes: [{ id: 'forets', nom: 'Forêts' }],
    mondes: ['world', 'world_nether'],
  },
  limites: { parOrdre: 8, staff: 16 },
};
const MODULE = { module: 'creatures', version: '1.0.0', empreinte: '12-1' };

const PRES = { type: 'joueur', uuid: JOUEUR };
const POSER = { espece: 'loup_blanc', nombre: 3, lieu: PRES };
const PAUSE = { pause: true };
const PLAFONDS = { versionBase: 12, joueur: 8, serveur: 60 };
const MONDES = { versionBase: 12, mondes: ['world'], zonesInterdites: [ZONE] };
const REGLES = {
  versionBase: 12,
  groupes: [{ id: 'forets', apparitions: [APPARITION] }],
};

describe('Créatures (HTTP)', () => {
  let app: INestApplication<App>;
  let user: RequestUser;
  let session: string;
  let deuxFacteurs: boolean;
  const journal: LogInput[] = [];
  const log = jest.fn((e: LogInput) => {
    journal.push(e);
    return Promise.resolve();
  });
  const logStrict = jest.fn(log);

  beforeEach(async () => {
    for (const niveau of ['log', 'warn', 'error'] as const) {
      jest.spyOn(Logger.prototype, niveau).mockImplementation(() => undefined);
    }
    journal.length = 0;
    session = randomUUID();
    deuxFacteurs = true;
    user = { sub: randomUUID(), uuid: 'x', role: Role.ADMIN, mfa: true };
    const prisma = {
      gameRequestNonce: { create: jest.fn().mockResolvedValue({}) },
      user: {
        findUnique: jest.fn(() =>
          Promise.resolve({
            twoFactorEnabled: deuxFacteurs,
            minecraftUsername: 'Lea',
          }),
        ),
      },
      auditLog: { findMany: jest.fn().mockResolvedValue([]) },
    };
    const config = {
      get: (k: string) =>
        k === 'REBORN_GAME_SECRETS' ? `dev:${SECRET}` : undefined,
    };
    const moduleRef = await Test.createTestingModule({
      controllers: [ConsoleJeuController, CreaturesController],
      providers: [
        ConsoleService,
        CreaturesService,
        JournalServeurs,
        PontService,
        { provide: PrismaService, useValue: prisma },
        { provide: AuditService, useValue: { log, logStrict } },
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
        limit: '1mb',
        verify: (req, _res, buf) => {
          (req as { rawBody?: Buffer }).rawBody = Buffer.from(buf);
        },
      }),
    );
    app.setGlobalPrefix('v1');
    app.useGlobalPipes(new RebornValidationPipe());
    await app.init();
  });

  afterEach(async () => {
    await app.close();
    jest.restoreAllMocks();
    log.mockClear();
    logStrict.mockClear();
  });

  interface Reponse {
    prochainMs: number;
    ecoute: boolean;
    pont: ReponsePont;
  }

  /** Un échange signé, comme RebornConsole ; sans `pont` : la version 1.0.0. */
  async function echanger(pont?: unknown): Promise<Reponse> {
    const corps = JSON.stringify({
      protocole: 1,
      session,
      etat: {},
      lignes: [],
      resultats: [],
      pont,
    });
    const ts = String(Math.floor(Date.now() / 1000));
    const nonce = randomUUID();
    const res = await request(app.getHttpServer())
      .post(CHEMIN)
      .set({
        'X-Reborn-Server': 'dev',
        'X-Reborn-Timestamp': ts,
        'X-Reborn-Nonce': nonce,
        'X-Reborn-Signature': createHmac('sha256', SECRET)
          .update(
            `REBORN-GAME-V1\nPOST\n${CHEMIN}\ndev\n${ts}\n${nonce}\n${corps}`,
            'utf8',
          )
          .digest('hex'),
        'Content-Type': 'application/json; charset=utf-8',
      })
      .send(corps)
      .expect(200);
    return res.body as Reponse;
  }

  const pont = (module: object = MODULE, resultats: object[] = []) => ({
    version: 1,
    modules: [module],
    resultats,
  });
  /** Le serveur a tout dit : état, réglages, catalogue. */
  const pret = () => echanger(pont({ ...MODULE, etat: ETAT, detail: DETAIL }));

  const reponse = async (envoi: request.Test) => (await envoi).body as unknown;
  const lire = (suite = '') =>
    request(app.getHttpServer()).get(`/v1/admin/creatures${suite}`);
  const ordre = (action: string, corps: object, serveur = 'dev') =>
    request(app.getHttpServer())
      .post(`/v1/admin/creatures/${serveur}/${action}`)
      .send(corps);
  const message = async (action: string, corps: object) => {
    const body = await reponse(ordre(action, corps).expect(400));
    return (body as { message: string | string[] }).message;
  };

  // ─────────── Lire ───────────

  it('liste : serveurs, installation, raison de la double authentification', async () => {
    await lire().expect(200, {
      raison: null,
      serveurs: [
        {
          id: 'dev',
          enLigne: false,
          derniereNouvelle: null,
          installation: 'inconnu',
          versionPlugin: null,
        },
      ],
    });
    await pret();
    user.mfa = false;
    const body = await reponse(lire().expect(200));
    expect(body).toEqual({
      raison: 'a_refaire',
      serveurs: [
        {
          id: 'dev',
          enLigne: true,
          derniereNouvelle: expect.any(Number) as number,
          installation: 'oui',
          versionPlugin: '1.0.0',
        },
      ],
    });
    deuxFacteurs = false;
    expect((await lire()).body).toMatchObject({ raison: 'a_activer' });
  });

  it('regarder : le serveur est prié d’envoyer son état, chaque seconde, puis le détail une seule fois', async () => {
    expect(await echanger(pont())).toMatchObject({
      prochainMs: 5000,
      ecoute: false,
      pont: { version: 1, suivis: [], ordres: [] },
    });
    const vide = await lire('/dev').expect(200);
    expect(vide.headers['cache-control']).toBe('no-store');
    expect(vide.body).toMatchObject({
      installation: 'oui',
      etatA: null,
      etat: null,
      empreinte: null,
      detail: null,
      ordres: [],
    });
    expect(await echanger(pont())).toMatchObject({
      prochainMs: 1000,
      ecoute: false,
      pont: { suivis: [{ module: 'creatures', empreinte: null }] },
    });
    expect((await pret()).pont.suivis).toEqual([
      { module: 'creatures', empreinte: '12-1' },
    ]);
    expect((await lire('/dev')).body).toEqual({
      enLigne: true,
      derniereNouvelle: expect.any(Number) as number,
      installation: 'oui',
      versionPlugin: '1.0.0',
      retardMs: 0,
      etatA: expect.any(Number) as number,
      etat: ETAT,
      empreinte: '12-1',
      detail: DETAIL,
      ordres: [],
    });
    // La page a déjà ce détail : il ne repart pas.
    expect((await lire('/dev?empreinte=12-1')).body).toMatchObject({
      empreinte: '12-1',
      detail: null,
    });
    expect((await lire('/dev?empreinte=11-1')).body).toMatchObject({
      detail: DETAIL,
    });
    await lire('/dev?empreinte=' + 'x'.repeat(65)).expect(400);
  });

  it('serveur inconnu : 404 partout', async () => {
    for (const chemin of ['/prod', '/prod/ordres']) {
      const body = await reponse(lire(chemin).expect(404));
      expect(body).toMatchObject({ message: 'Serveur introuvable.' });
    }
    await ordre('pause', PAUSE, 'prod').expect(404);
  });

  it('pont illisible : 200, la console continue', async () => {
    for (const faux of ['x', 3, [], { version: 9 }, { version: 1 }]) {
      expect(await echanger(faux)).toMatchObject({ pont: { version: 1 } });
    }
  });

  // ─────────── Ordres ───────────

  it('faire apparaître : 201, au journal, chez le serveur, puis l’issue', async () => {
    await pret();
    const body = await reponse(
      ordre('apparaitre', {
        ...POSER,
        dureeMin: 45,
        lieu: { ...PRES, monde: 'ignore' },
      }).expect(201),
    );
    const { id, expireA } = body as { id: string; expireA: number };
    expect(body).toEqual({ id, action: 'apparaitre', expireA });
    const lieu = { type: 'joueur', uuid: JOUEUR, distance: 12 };
    const resume = 'Faire apparaître 3 loups blancs près de Hinata';
    const donnees = { espece: 'loup_blanc', nombre: 3, dureeMin: 45, lieu };
    expect(journal).toEqual([
      {
        actorId: user.sub,
        action: 'creatures.apparaitre',
        targetEntity: 'creatures:dev',
        metadata: {
          id,
          resume,
          ...donnees,
          lieu: { ...lieu, pseudo: 'Hinata' },
        },
        source: 'panel',
      },
    ]);

    const recu = await echanger(pont());
    expect(recu.prochainMs).toBe(1000);
    expect(recu.pont.ordres).toEqual([
      {
        id,
        module: 'creatures',
        action: 'apparaitre',
        donnees,
        acteur: 'Lea',
        expireA,
      },
    ]);
    const detail = '3 loups blancs posés près de Hinata.';
    const fini = await echanger(pont(MODULE, [{ id, etat: 'faite', detail }]));
    expect(fini.pont.ordres).toEqual([]);
    const suivi = {
      id,
      action: 'apparaitre',
      resume,
      acteur: 'Lea',
      t: expect.any(Number) as number,
      etat: 'faite',
      detail,
    };
    expect((await lire('/dev')).body).toMatchObject({ ordres: [suivi] });
    expect((await lire('/dev/ordres?limite=5')).body).toEqual({
      ordres: [suivi],
    });
    expect(journal[1]).toMatchObject({
      action: 'creatures.issue',
      targetEntity: 'creatures:dev',
      source: 'system',
      metadata: { id, action: 'apparaitre', issue: 'faite', detail },
    });
    await lire('/dev/ordres?limite=0').expect(400);
    await lire('/dev/ordres?limite=101').expect(400);
  });

  it('faire apparaître à un endroit : hauteur facultative, durée laissée au serveur', async () => {
    await pret();
    const lieu = { type: 'endroit', monde: 'world_nether', x: 5, z: -9 };
    await ordre('apparaitre', { ...POSER, lieu }).expect(201);
    const [recu] = (await echanger(pont())).pont.ordres;
    expect(recu.donnees).toEqual({
      espece: 'loup_blanc',
      nombre: 3,
      lieu: { ...lieu, y: null },
    });
  });

  it('chaque réglage part avec sa version, et l’avant / après au journal', async () => {
    await pret();
    await ordre('plafonds', PLAFONDS).expect(201);
    await ordre('mondes', {
      versionBase: 12,
      mondes: ['world', 'world_nether'],
      // Tracée à l'envers.
      zonesInterdites: [{ ...ZONE, nom: ' Port ', x1: 200, x2: -200 }],
    }).expect(201);
    await ordre('regles', {
      versionBase: 12,
      groupes: [
        { id: 'neige', apparitions: [] },
        { id: 'forets', apparitions: [{ ...APPARITION, quantite: 3 }] },
      ],
    }).expect(201);
    await ordre('pause', { pause: false }).expect(201);
    await ordre('retirer', { espece: 'sanglier', origine: 'auto' }).expect(201);

    const { ordres } = (await echanger(pont())).pont;
    expect(ordres.map((o) => [o.action, o.donnees])).toEqual([
      ['plafonds', PLAFONDS],
      [
        'mondes',
        {
          versionBase: 12,
          mondes: ['world', 'world_nether'],
          zonesInterdites: [{ ...ZONE, nom: 'Port' }],
        },
      ],
      [
        'regles',
        {
          versionBase: 12,
          groupes: [
            { id: 'forets', apparitions: [{ ...APPARITION, quantite: 3 }] },
          ],
        },
      ],
      ['pause', { pause: false }],
      ['retirer', { espece: 'sanglier', origine: 'auto' }],
    ]);
    expect(journal.map((e) => e.metadata)).toMatchObject([
      {
        versionBase: 12,
        changements: [
          { champ: 'Créatures autour d’un joueur', avant: '6', apres: '8' },
        ],
      },
      { changements: [{}, {}, {}] },
      {
        resume: 'Régler les apparitions : 1 changement',
        changements: [
          { champ: 'Forêts, Sanglier : quantité', avant: '1', apres: '3' },
        ],
      },
      { resume: 'Relancer les apparitions', pause: false },
      { espece: 'sanglier', origine: 'auto' },
    ]);
  });

  // ─────────── Refus ───────────

  it('formes et bornes : 400, avec une phrase qui nomme le champ', async () => {
    await pret();
    const poser = (o: object) => message('apparaitre', { ...POSER, ...o });
    expect(await poser({ nombre: 9 })).toEqual(['nombre : de 1 à 8.']);
    expect(await poser({ nombre: 2.5 })).toEqual([
      'nombre : nombre entier, de 1 à 8.',
    ]);
    expect(await poser({ nombre: '3' })).toEqual(['nombre : de 1 à 8.']);
    expect(await poser({ dureeMin: 4 })).toEqual(['dureeMin : de 5 à 120.']);
    expect(await poser({ espece: '../x' })).toEqual([
      'espece : nom d’une créature attendu.',
    ]);
    expect(await poser({ lieu: undefined })).toEqual([
      'lieu : joueur ou endroit attendu.',
    ]);
    expect(await poser({ lieu: { ...PRES, distance: 40 } })).toEqual([
      'lieu.distance : de 6 à 32.',
    ]);
    expect(await poser({ lieu: { type: 'joueur', uuid: 'x' } })).toEqual([
      'lieu.uuid : joueur attendu.',
    ]);
    expect(
      await poser({ lieu: { type: 'endroit', monde: 'world', x: 1.5, z: 0 } }),
    ).toEqual(['lieu.x : nombre entier, de -30000000 à 30000000.']);
    expect(await poser({ commande: 'op x' })).toEqual([
      'commande: champ inconnu.',
    ]);
    expect(await message('pause', { pause: 'oui' })).toEqual([
      'pause : vrai ou faux attendu.',
    ]);
    expect(await message('retirer', { origine: 'toutes' })).toEqual([
      'espece : nom d’une créature attendu, ou null pour les retirer toutes.',
    ]);
    expect(await message('plafonds', { ...PLAFONDS, joueur: 16 })).toEqual([
      'joueur : de 0 à 15.',
    ]);
    expect(
      await message('mondes', { ...MONDES, mondes: ['world', 'world'] }),
    ).toEqual(['mondes : le même monde est écrit deux fois.']);
    expect(
      await message('mondes', {
        ...MONDES,
        zonesInterdites: [{ ...ZONE, nom: ' ' }],
      }),
    ).toEqual(['zonesInterdites.0.nom : 1 à 40 caractères attendus.']);
    const regles = (apparitions: unknown, id = 'forets') =>
      message('regles', { versionBase: 12, groupes: [{ id, apparitions }] });
    expect(await regles([{ ...APPARITION, quantite: 0 }])).toEqual([
      'groupes.0.apparitions.0.quantite : de 0,05 à 10.',
    ]);
    expect(
      await regles([{ ...APPARITION, groupeMin: 4, groupeMax: 2 }]),
    ).toEqual([
      'groupes.0.apparitions.0.groupeMax : au moins le plus petit nombre du groupe.',
    ]);
    expect(await regles([APPARITION, APPARITION])).toEqual([
      'groupes.0.apparitions : la même créature est écrite deux fois.',
    ]);
    expect(await regles([], 'lune')).toEqual([
      'groupes.0.id : groupe de biomes inconnu.',
    ]);
    for (const faux of [null, 'x', [null], [[]], Array(9).fill(APPARITION)]) {
      await regles(faux);
    }
    for (const groupes of [undefined, {}, [null], ['x'], Array(16).fill({})]) {
      await message('regles', { versionBase: 12, groupes });
    }
    expect(journal).toEqual([]);
    expect((await echanger(pont())).pont.ordres).toEqual([]);
  });

  it('créature ou monde inconnu de ce serveur, créature en panne : 400', async () => {
    await pret();
    expect(await message('apparaitre', { ...POSER, espece: 'dragon' })).toBe(
      'espece : la créature « dragon » n’existe pas sur ce serveur.',
    );
    expect(await message('apparaitre', { ...POSER, espece: 'ours' })).toBe(
      'espece : Ours est en panne sur ce serveur.',
    );
    const lieu = { type: 'endroit', monde: 'lune', x: 0, y: 70, z: 0 };
    expect(await message('apparaitre', { ...POSER, lieu })).toBe(
      'lieu.monde : le monde « lune » n’existe pas sur ce serveur.',
    );
    await message('retirer', { espece: 'dragon', origine: 'toutes' });
    await message('mondes', { ...MONDES, mondes: ['lune'] });
    await message('mondes', {
      ...MONDES,
      zonesInterdites: [{ ...ZONE, monde: 'lune' }],
    });
    await message('regles', {
      versionBase: 12,
      groupes: [
        { id: 'forets', apparitions: [{ ...APPARITION, espece: 'dragon' }] },
      ],
    });
    expect(journal).toEqual([]);
  });

  it('espèce réglée dont le fichier a disparu : le reste s’enregistre quand même', async () => {
    const regles = {
      ...DETAIL.regles,
      mondes: ['world', 'ferme'],
      groupes: [
        { id: 'forets', apparitions: [{ ...APPARITION, espece: 'cerf' }] },
      ],
    };
    await echanger(pont({ ...MODULE, detail: { ...DETAIL, regles } }));
    await ordre('regles', {
      versionBase: 12,
      groupes: regles.groupes,
    }).expect(201);
    await ordre('mondes', { ...MONDES, mondes: ['world', 'ferme'] }).expect(
      201,
    );
  });

  it('tout retirer : à confirmer ; marche même sans catalogue, comme la pause', async () => {
    await echanger(pont());
    const body = await reponse(
      ordre('retirer', {
        espece: null,
        origine: 'toutes',
      }).expect(409),
    );
    expect(body).toMatchObject({
      code: 'CONFIRMATION_REQUISE',
      message:
        'Toutes les créatures vont être retirées : confirme pour continuer.',
    });
    await ordre('retirer', {
      espece: null,
      origine: 'toutes',
      confirme: true,
    }).expect(201);
    await ordre('pause', PAUSE).expect(201);
    const { ordres } = (await echanger(pont())).pont;
    // `confirme` ne regarde que l'API.
    expect(ordres.map((o) => o.donnees)).toEqual([
      { espece: null, origine: 'toutes' },
      { pause: true },
    ]);
  });

  it('réglages pas encore arrivés, ou changés entre-temps : 409', async () => {
    await echanger(pont());
    for (const [action, corps] of [
      ['apparaitre', POSER],
      ['retirer', { espece: 'sanglier', origine: 'toutes' }],
      ['plafonds', PLAFONDS],
      ['mondes', MONDES],
      ['regles', REGLES],
    ] as const) {
      const body = await reponse(ordre(action, corps).expect(409));
      expect(body).toMatchObject({ code: 'ETAT_INCONNU' });
    }
    await pret();
    for (const [action, corps] of [
      ['plafonds', PLAFONDS],
      ['mondes', MONDES],
      ['regles', REGLES],
    ] as const) {
      const vieux = { ...corps, versionBase: 11 };
      const body = await reponse(ordre(action, vieux).expect(409));
      expect(body).toMatchObject({ code: 'REGLAGES_CHANGES' });
    }
    expect(journal).toEqual([]);
  });

  it('ancien RebornConsole, module absent, hors ligne : 409, dit clairement', async () => {
    expect((await ordre('pause', PAUSE).expect(409)).body).toMatchObject({
      code: 'HORS_LIGNE',
    });
    // 1.0.0 : n'envoie jamais de pont ; sa console marche.
    for (let i = 0; i < 3; i++) await echanger();
    expect((await lire('/dev')).body).toMatchObject({
      enLigne: true,
      installation: 'console_ancienne',
    });
    expect((await ordre('pause', PAUSE).expect(409)).body).toMatchObject({
      code: 'NON_INSTALLE',
      message: 'Créatures n’est pas installé sur ce serveur.',
    });
    // 1.1.0, sans ShinobiCreatures.
    session = randomUUID();
    await echanger();
    await echanger({ version: 1, modules: [] });
    expect((await lire('/dev')).body).toMatchObject({ installation: 'absent' });
    await ordre('pause', PAUSE).expect(409);
    expect(journal).toEqual([]);
  });

  it('double authentification : exigée pour tout changement, pause comprise', async () => {
    await pret();
    user.mfa = false;
    for (const [action, corps] of [
      ['pause', PAUSE],
      ['apparaitre', POSER],
      ['retirer', { espece: null, origine: 'toutes' }],
      ['plafonds', PLAFONDS],
      ['mondes', MONDES],
      ['regles', REGLES],
    ] as const) {
      const body = await reponse(ordre(action, corps).expect(403));
      expect(body).toMatchObject({
        code: 'DOUBLE_AUTH_REQUISE',
        raison: 'a_refaire',
      });
    }
    await lire('/dev').expect(200);
    expect(journal).toEqual([]);
  });

  it('grades : voir, poser, régler', async () => {
    await pret();
    const essayer = async (role: Role) => {
      user.role = role;
      const statuts = [
        await lire('/dev'),
        await ordre('pause', PAUSE),
        await ordre('retirer', { espece: 'sanglier', origine: 'auto' }),
        await ordre('plafonds', PLAFONDS),
      ];
      return statuts.map((r) => r.status);
    };
    expect(await essayer(Role.HELPER)).toEqual([403, 403, 403, 403]);
    expect(await essayer(Role.ANIMATEUR)).toEqual([200, 201, 201, 403]);
    expect(await essayer(Role.GAME_DESIGNER)).toEqual([200, 201, 403, 201]);
    expect(await essayer(Role.RESPONSABLE)).toEqual([200, 201, 201, 201]);
  });

  it('joueurs en ligne : seulement pour qui pose des créatures', async () => {
    await pret();
    const vus = async (role: Role) => {
      user.role = role;
      const body = await reponse(lire('/dev').expect(200));
      const { etat } = body as { etat: typeof ETAT };
      // Le reste de l'état ne dépend pas du grade.
      expect({ ...etat, joueurs: [] }).toEqual({ ...ETAT, joueurs: [] });
      return etat.joueurs;
    };
    for (const role of [Role.GAME_DESIGNER, Role.DEVELOPPEUR]) {
      expect(await vus(role)).toEqual([]);
    }
    for (const role of [
      Role.ANIMATEUR,
      Role.MODERATOR,
      Role.RESPONSABLE,
      Role.ADMIN,
      Role.OWNER,
    ]) {
      expect(await vus(role)).toEqual(ETAT.joueurs);
    }
  });

  it('serveur qui démarre : ni « à mettre à jour », ni « pas installé »', async () => {
    await echanger();
    for (let i = 0; i < 6; i++) {
      await echanger({ version: 1, pret: false, resultats: [] });
    }
    expect((await lire('/dev')).body).toMatchObject({
      enLigne: true,
      installation: 'inconnu',
      etat: null,
    });
    expect((await ordre('pause', PAUSE).expect(409)).body).toMatchObject({
      code: 'ETAT_INCONNU',
    });
    await pret();
    expect((await lire('/dev')).body).toMatchObject({ installation: 'oui' });
  });

  it('débit : le 21e ordre attend, la pause passe encore', async () => {
    await pret();
    const retirer = { espece: 'sanglier', origine: 'auto' };
    for (let i = 0; i < 20; i++) {
      // Refusé ou non, un ordre demandé compte.
      await ordre('retirer', { ...retirer, espece: 'dragon' }).expect(400);
    }
    const body = await reponse(ordre('retirer', retirer).expect(429));
    expect(body).toMatchObject({
      code: 'TROP_DE_DEMANDES',
      message: expect.stringMatching(
        /^20 ordres par minute au plus : réessaie dans \d+ s\.$/,
      ) as string,
    });
    await ordre('pause', PAUSE).expect(201);
  });

  it('journal en panne : 503, rien ne part', async () => {
    await pret();
    logStrict.mockRejectedValueOnce(new Error('base coupée'));
    const body = await reponse(ordre('pause', PAUSE).expect(503));
    expect(body).toMatchObject({ code: 'JOURNAL_INDISPONIBLE' });
    expect((await echanger(pont())).pont.ordres).toEqual([]);
  });
});
