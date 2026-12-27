import {
  type ExecutionContext,
  type INestApplication,
  Logger,
} from '@nestjs/common';
import { Test } from '@nestjs/testing';
import { Prisma, Role } from '@prisma/client';
import { json } from 'express';
import { createHmac, randomUUID } from 'node:crypto';
import {
  existsSync,
  mkdtempSync,
  readdirSync,
  readFileSync,
  rmSync,
  writeFileSync,
} from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { crc32, deflateSync } from 'node:zlib';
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
import { CarteJeuController } from './carte-jeu.controller';
import { CarteController, TuilesPublicController } from './carte.controller';
import { CarteService, type VueCarte } from './carte.service';
import {
  adresseTuiles,
  empreinteMonde,
  PNG_MAX,
  TUILES_MAX,
  TuilesService,
} from './carte.tuiles';
import { LumieresController } from './lumieres.controller';
import { LumieresService } from './lumieres.service';
import { MeteoController } from './meteo.controller';
import { MeteoService } from './meteo.service';

// Contrat bout à bout de la page « Carte », par HTTP et sur un vrai dossier :
// l'échange et les tuiles signés de RebornConsole d'un côté, les routes du panel
// de l'autre. Seuls le jeton, la base et l'écriture du journal sont simulés. Ce
// que ces modules partagent avec les créatures (installation, hors ligne, débit,
// journal en panne) est éprouvé dans creatures.controller.spec.ts.

const SECRET = 'secret-du-serveur-dev-32-caracteres-mini';
const ECHANGE = '/v1/game/console/echange';
const TUILES = '/v1/game/carte/tuiles';
const JOUEUR = '7c1f0a52-3d0b-4c8e-9f0e-6a1f2b3c4d5e';
const NOMBRE = expect.any(Number) as number;
const TEXTE = expect.any(String) as string;

/** Vrai PNG uni, transparent si `couleur` vaut 0. */
function png(couleur = 0, cote = 256): Buffer {
  const bloc = (type: string, donnees: Buffer) => {
    const corps = Buffer.concat([Buffer.from(type, 'latin1'), donnees]);
    const bouts = [Buffer.alloc(4), corps, Buffer.alloc(4)];
    bouts[0].writeUInt32BE(donnees.length);
    bouts[2].writeUInt32BE(crc32(corps));
    return Buffer.concat(bouts);
  };
  const entete = Buffer.alloc(13);
  entete.writeUInt32BE(cote, 0);
  entete.writeUInt32BE(cote, 4);
  entete.set([8, 6], 8);
  const lignes = Buffer.alloc(cote * (1 + 4 * cote), couleur);
  for (let y = 0; y < cote; y++) lignes[y * (1 + 4 * cote)] = 0;
  return Buffer.concat([
    Buffer.from('89504e470d0a1a0a', 'hex'),
    bloc('IHDR', entete),
    bloc('IDAT', deflateSync(lignes)),
    bloc('IEND', Buffer.alloc(0)),
  ]);
}
const tuile = (o: object = {}) => ({
  protocole: 1,
  monde: 'world',
  tx: 3,
  tz: -2,
  png: png().toString('base64'),
  ...o,
});

// Ce que le jeu envoie (formes-jeu.md) : jamais de null.
const CARTE = {
  module: 'carte',
  version: '1.2.0',
  empreinte: '1.2.0',
  etat: {
    mondes: [
      { nom: 'world', dessinable: true },
      { nom: 'world_nether', dessinable: false },
    ],
    joueurs: [
      { uuid: JOUEUR, pseudo: 'Hinata', monde: 'world', x: 120, y: 70, z: -45 },
    ],
    attente: 4,
  },
  detail: { limites: { rayonMax: 1024 } },
};
const ZONE = {
  id: 1,
  nom: 'Désert',
  monde: 'world',
  x: 120,
  z: -45,
  rayon: 150,
  type: 'sable',
  intensite: 80,
  finA: 1798288200000,
  source: 'panel',
  auteur: 'Lea',
};
const METEO = {
  module: 'meteo',
  version: '1.0.0',
  empreinte: '7-abc-1f',
  etat: { total: 2, globale: { type: 'pluie', intensite: 55 } },
  detail: {
    limites: { zones: 64, rayonMin: 8, rayonMax: 2000 },
    types: [{ id: 'blizzard', nom: 'Blizzard', visibilite: true }],
    zones: [
      ZONE,
      { ...ZONE, id: 2, nom: undefined, finA: undefined, source: 'jeu' },
    ],
    globale: { type: 'pluie', intensite: 55 },
    mondes: [
      { nom: 'world', meteo: { type: 'brume', intensite: 40 } },
      { nom: 'world_nether' },
    ],
  },
};
const LUMIERE = {
  id: 12,
  nom: 'Porte nord',
  monde: 'world',
  x: 120,
  y: 68,
  z: -45,
  niveau: 12,
  allumee: true,
  auteur: 'Lea',
  poseeA: 1798286400000,
};
const LUMIERES = {
  module: 'lumieres',
  version: '1.0.0',
  empreinte: '3-abc',
  etat: { total: 2, allumees: 1 },
  detail: {
    limites: { total: 200, niveauMax: 15, hauteurMax: 32 },
    lumieres: [LUMIERE, { ...LUMIERE, id: 13, nom: undefined, allumee: false }],
  },
};

describe('Carte, météo et lumières (HTTP, vrai dossier)', () => {
  const avant = { ...process.env };
  let app: INestApplication<App>;
  let racine: string;
  let user: RequestUser;
  let session: string;
  const nonces = new Set<string>();
  const journal: LogInput[] = [];
  const noter = (e: LogInput) => Promise.resolve(void journal.push(e));

  /** Une API neuve sur le même dossier : un redémarrage. */
  async function demarrer() {
    const prisma = {
      gameRequestNonce: {
        create: ({ data }: { data: { nonce: string } }) => {
          if (nonces.has(data.nonce)) {
            return Promise.reject(
              new Prisma.PrismaClientKnownRequestError('unique', {
                code: 'P2002',
                clientVersion: 'x',
              }),
            );
          }
          nonces.add(data.nonce);
          return Promise.resolve({});
        },
      },
      user: {
        findUnique: () =>
          Promise.resolve({ twoFactorEnabled: true, minecraftUsername: 'Lea' }),
      },
      auditLog: { findMany: () => Promise.resolve([]) },
    };
    const config = {
      get: (k: string) =>
        k === 'REBORN_GAME_SECRETS' ? `dev:${SECRET}` : undefined,
    };
    const moduleRef = await Test.createTestingModule({
      controllers: [
        ConsoleJeuController,
        CarteJeuController,
        CarteController,
        TuilesPublicController,
        MeteoController,
        LumieresController,
      ],
      providers: [
        ConsoleService,
        CarteService,
        TuilesService,
        MeteoService,
        LumieresService,
        JournalServeurs,
        PontService,
        { provide: PrismaService, useValue: prisma },
        { provide: AuditService, useValue: { log: noter, logStrict: noter } },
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
  }
  const redemarrer = async () => {
    await app.close();
    await demarrer();
  };

  beforeEach(async () => {
    for (const niveau of ['log', 'warn', 'error'] as const) {
      jest.spyOn(Logger.prototype, niveau).mockImplementation(() => undefined);
    }
    racine = mkdtempSync(join(tmpdir(), 'carte-'));
    process.env.REBORN_UPLOAD_DIR = racine;
    process.env.REBORN_PUBLIC_API_URL = '';
    process.env.JWT_SECRET = 'secret-d-essai';
    journal.length = 0;
    session = randomUUID();
    user = { sub: randomUUID(), uuid: 'x', role: Role.ADMIN, mfa: true };
    await demarrer();
  });

  afterEach(async () => {
    await app.close();
    rmSync(racine, { recursive: true, force: true });
    process.env = { ...avant };
    jest.restoreAllMocks();
  });

  /** Un envoi signé, comme ApiJeu.java. */
  function poster(chemin: string, corps: object, nonce: string = randomUUID()) {
    const brut = JSON.stringify(corps);
    const ts = String(Math.floor(Date.now() / 1000));
    return request(app.getHttpServer())
      .post(chemin)
      .set({
        'X-Reborn-Server': 'dev',
        'X-Reborn-Timestamp': ts,
        'X-Reborn-Nonce': nonce,
        'X-Reborn-Signature': createHmac('sha256', SECRET)
          .update(
            `REBORN-GAME-V1\nPOST\n${chemin}\ndev\n${ts}\n${nonce}\n${brut}`,
          )
          .digest('hex'),
        'Content-Type': 'application/json; charset=utf-8',
      })
      .send(brut);
  }
  const envoyer = (o: object = {}) => poster(TUILES, tuile(o));

  /** Un échange de la console ; sans argument, le serveur a tout dit. */
  async function echanger(
    modules: object[] = [CARTE, METEO, LUMIERES],
    resultats: object[] = [],
  ): Promise<ReponsePont> {
    const res = await poster(ECHANGE, {
      protocole: 1,
      session,
      etat: {},
      lignes: [],
      resultats: [],
      pont: { version: 1, modules, resultats },
    }).expect(200);
    return (res.body as { pont: ReponsePont }).pont;
  }

  const lire = (chemin: string) =>
    request(app.getHttpServer()).get(`/v1/admin/${chemin}`);
  const carte = async (empreinte = '') => {
    const res = await lire(`carte/dev?empreinte=${empreinte}`).expect(200);
    return res.body as VueCarte;
  };
  const ordre = (chemin: string, corps: object = {}) => {
    const [module, action] = chemin.split('/');
    return request(app.getHttpServer())
      .post(`/v1/admin/${module}/dev/${action}`)
      .send(corps);
  };
  const dossier = (...suite: string[]) =>
    join(racine, '.cartes', 'dev', ...suite);
  const WORLD = empreinteMonde('world');

  // ─────────── Tuiles reçues du jeu ───────────

  describe('réception d’une tuile', () => {
    it('200 signé, un fichier sous l’empreinte du monde, rien au journal', async () => {
      const nonce = randomUUID();
      const monde = '../Île/été';
      const res = await poster(TUILES, tuile({ monde }), nonce).expect(200);
      expect(res.text).toBe('{}');
      expect(res.headers['x-reborn-response-signature']).toBe(
        createHmac('sha256', SECRET)
          .update(`REBORN-REPONSE-V1\n${nonce}\n{}`)
          .digest('hex'),
      );
      expect(readdirSync(dossier())).toEqual([empreinteMonde(monde)]);
      expect(readdirSync(dossier(empreinteMonde(monde))).sort()).toEqual([
        '3_-2.png',
        'monde.txt',
      ]);
      expect(
        readFileSync(dossier(empreinteMonde(monde), '3_-2.png')).equals(png()),
      ).toBe(true);
      expect(journal).toEqual([]);
    });

    it('signature absente, fausse ou rejouée : 401, rien d’écrit', async () => {
      await request(app.getHttpServer()).post(TUILES).send(tuile()).expect(401);
      await poster(TUILES, tuile())
        .set('X-Reborn-Signature', '0'.repeat(64))
        .expect(401);
      const nonce = randomUUID();
      await poster(TUILES, tuile({ protocole: 2 }), nonce).expect(400);
      await poster(TUILES, tuile(), nonce).expect(401);
      expect(existsSync(dossier())).toBe(false);
    });

    it('mal formée : 400, que RebornConsole ne renvoie pas', async () => {
      const lourde = Buffer.concat([png(), Buffer.alloc(PNG_MAX)]);
      for (const [faux, message] of [
        [{ protocole: 2 }, /^protocole : version 1/],
        [{ monde: '' }, /^monde : 1 à 128/],
        [{ monde: 'x'.repeat(129) }, /^monde/],
        [{ tx: 1.5 }, /^tx : nombre entier, de -117188 à 117187/],
        [{ tz: 117_188 }, /^tz/],
        [{ tz: '1' }, /^tz/],
        [{ png: 3 }, /^png : texte/],
        [{ png: '' }, /^png : image PNG de 256 × 256/],
        [{ png: Buffer.from('GIF89a').toString('base64') }, /^png/],
        [{ png: png(0, 128).toString('base64') }, /^png/],
        [{ png: lourde.toString('base64') }, /400 Ko au plus/],
        [{ de: 'trop' }, /^de: champ inconnu/],
      ] as const) {
        const res = await envoyer(faux).expect(400);
        const recu = [
          (res.body as { message: string | string[] }).message,
        ].flat();
        expect(recu).toEqual([expect.stringMatching(message)]);
      }
      expect(existsSync(dossier(WORLD))).toBe(false);
    });

    it('débit : 120 par minute et par serveur, deux fois ce que le jeu envoie', async () => {
      let passees = 0;
      let res = await envoyer({ png: '' });
      while (res.status === 400) {
        passees++;
        res = await envoyer({ png: '' });
      }
      expect(res.status).toBe(429);
      expect(passees).toBeGreaterThanOrEqual(120);
      expect(Number(res.headers['retry-after'])).toBeGreaterThan(0);
      // L'échange de la console a son propre débit.
      await echanger();
    });

    it(`${TUILES_MAX} par serveur : une neuve est refusée, une connue se met à jour`, async () => {
      await envoyer().expect(200);
      await envoyer({ monde: 'autre' }).expect(200);
      for (let x = 0; x < TUILES_MAX - 2; x++) {
        writeFileSync(dossier(WORLD, `${x}_7.png`), '');
      }
      await redemarrer();
      const res = await envoyer({ tx: 9 }).expect(400);
      expect((res.body as { message: string }).message).toBe(
        'Limite atteinte : 2000 tuiles de carte par serveur.',
      );
      await envoyer({ png: png(200).toString('base64') }).expect(200);
    });
  });

  // ─────────── Carte ───────────

  it('la carte : tuiles, joueurs, dessin en cours ; les tuiles une seule fois', async () => {
    await envoyer().expect(200);
    await carte();
    expect((await echanger()).suivis).toEqual([
      { module: 'carte', empreinte: '1.2.0' },
    ]);
    const vue = await carte();
    expect(vue).toEqual({
      enLigne: true,
      derniereNouvelle: NOMBRE,
      installation: 'oui',
      versionPlugin: '1.2.0',
      retardMs: 0,
      etatA: NOMBRE,
      empreinte: TEXTE,
      mondes: [
        {
          nom: 'world',
          dessinable: true,
          charge: true,
          adresse: adresseTuiles('dev', WORLD),
          tuiles: [{ x: 3, z: -2, v: TEXTE }],
        },
        {
          nom: 'world_nether',
          dessinable: false,
          charge: true,
          adresse: TEXTE,
          tuiles: [],
        },
      ],
      joueurs: CARTE.etat.joueurs,
      travail: null,
      attente: 4,
      limites: { rayonMin: 64, rayonMax: 1024 },
      ordres: [],
    });
    const travail = { monde: 'world', fait: 120, total: 1089 };
    await echanger([{ ...CARTE, etat: { ...CARTE.etat, travail } }]);
    expect(await carte(vue.empreinte)).toMatchObject({
      travail,
      empreinte: vue.empreinte,
      mondes: [{ tuiles: null }, { tuiles: null }],
    });
  });

  it('une image renvoyée à l’identique ne change rien ; une autre change « v »', async () => {
    await envoyer().expect(200);
    const un = await carte();
    await envoyer().expect(200);
    expect(await carte()).toEqual(un);
    await envoyer({ png: png(200).toString('base64') }).expect(200);
    const deux = await carte(un.empreinte);
    expect(deux.empreinte).not.toBe(un.empreinte);
    expect(deux.mondes[0].tuiles![0].v).not.toBe(un.mondes[0].tuiles![0].v);
    expect(
      readdirSync(dossier(WORLD)).filter((f) => f.endsWith('.tmp')),
    ).toEqual([]);
  });

  it('l’API redémarre : la carte reste, même serveur éteint et dossier abîmé', async () => {
    await envoyer().expect(200);
    await envoyer({ monde: 'autre' }).expect(200);
    const v = (await carte()).mondes[0].tuiles![0].v;
    writeFileSync(dossier('intrus.txt'), '');
    writeFileSync(dossier(WORLD, '3_-2.png.x.tmp'), 'coupé');
    writeFileSync(dossier(empreinteMonde('autre'), 'monde.txt'), 'abîmé');
    await redemarrer();
    const vue = await carte();
    expect(vue).toMatchObject({ enLigne: false, joueurs: [], attente: 0 });
    expect(vue.mondes).toEqual([
      {
        nom: 'world',
        dessinable: true,
        charge: false,
        adresse: TEXTE,
        tuiles: [{ x: 3, z: -2, v }],
      },
    ]);
    expect(readdirSync(dossier(WORLD)).sort()).toEqual([
      '3_-2.png',
      'monde.txt',
    ]);
    // Son nom revient avec la tuile suivante.
    await envoyer({ monde: 'autre', tx: 4 }).expect(200);
    const autre = (await carte()).mondes.find((m) => m.nom === 'autre');
    expect(autre?.tuiles).toHaveLength(2);
  });

  it('nom d’un monde perdu : il revient quand le serveur l’annonce, avec ses images', async () => {
    await envoyer().expect(200);
    rmSync(dossier(WORLD, 'monde.txt'));
    await redemarrer();
    const muette = await carte();
    expect(muette.mondes).toEqual([]);
    await echanger();
    const vue = await carte(muette.empreinte);
    expect(vue.mondes[0]).toMatchObject({
      nom: 'world',
      charge: true,
      tuiles: [{ x: 3, z: -2 }],
    });
    // Une seule fois : ces images ne sont pas renvoyées chaque seconde.
    expect((await carte(vue.empreinte)).mondes[0].tuiles).toBeNull();
    expect(readFileSync(dossier(WORLD, 'monde.txt'), 'utf8')).toBe('world');
    await redemarrer();
    expect((await carte()).mondes).toMatchObject([{ nom: 'world' }]);
  });

  it('monde qui n’est plus sur le serveur : sa carte reste, marquée', async () => {
    await envoyer({ monde: 'ancien' }).expect(200);
    await carte();
    await echanger();
    expect(
      (await carte()).mondes.map(({ nom, charge }) => [nom, charge]),
    ).toEqual([
      ['world', true],
      ['world_nether', true],
      ['ancien', false],
    ]);
  });

  it('image signée : lisible sans jeton, gardée longtemps, et rien d’autre', async () => {
    await envoyer().expect(200);
    await envoyer({ monde: 'autre', tx: 5 }).expect(200);
    const [{ adresse, tuiles }] = (await carte()).mondes;
    const url = adresse
      .replace('http://localhost:3000', '')
      .replace('{x}', '3')
      .replace('{z}', '-2')
      .replace('{v}', tuiles![0].v);
    const voir = (u: string) => request(app.getHttpServer()).get(u);
    const res = await voir(url).expect(200);
    expect(res.headers['content-type']).toBe('image/png');
    expect(res.headers['x-content-type-options']).toBe('nosniff');
    expect(res.headers['cache-control']).toBe(
      'private, max-age=31536000, immutable',
    );
    expect((res.body as Buffer).equals(png())).toBe(true);

    const passee = adresseTuiles('dev', WORLD, Date.now() - 3 * 86_400_000)
      .replace('http://localhost:3000', '')
      .replace('{x}_{z}', '3_-2');
    for (const faux of [
      url.replace(/sig=.*/, `sig=${'0'.repeat(64)}`),
      url.replace(/&sig=.*/, ''),
      url.replace(/exp=\d+/, (e) => `${e}0`),
      passee,
      // Autre monde, autre serveur, autre fichier.
      url.replace(WORLD, empreinteMonde('autre')).replace('3_-2', '5_-2'),
      url.replace('/dev/', '/prod/'),
      url.replace('3_-2.png', 'monde.txt'),
      url.replace('3_-2.png', '..%2F..%2Fdev%2F3_-2.png'),
      url.replace('3_-2', '99_99'),
    ]) {
      await voir(faux).expect(404);
    }
  });

  it('même adresse toute la journée, valable encore un jour après', () => {
    const matin = Date.UTC(2026, 11, 27, 0, 0, 1);
    const adresse = adresseTuiles('dev', WORLD, matin);
    expect(adresseTuiles('dev', WORLD, matin + 86_000_000)).toBe(adresse);
    expect(adresseTuiles('dev', WORLD, matin + 86_400_000)).not.toBe(adresse);
    const exp = Number(/exp=(\d+)/.exec(adresse)![1]);
    expect(exp).toBe(Date.UTC(2026, 11, 29) / 1000);
  });

  // ─────────── Lire la météo et les lumières ───────────

  it.each([
    [
      'meteo',
      METEO.empreinte,
      { total: 2, globale: { type: 'pluie', intensite: 55, resteS: null } },
      {
        ...METEO.detail,
        zones: [ZONE, { ...ZONE, id: 2, nom: null, finA: null, source: 'jeu' }],
        globale: { type: 'pluie', intensite: 55, finA: null },
        mondes: [
          { nom: 'world', meteo: { type: 'brume', intensite: 40, finA: null } },
          { nom: 'world_nether', meteo: null },
        ],
      },
    ],
    [
      'lumieres',
      LUMIERES.empreinte,
      LUMIERES.etat,
      {
        ...LUMIERES.detail,
        lumieres: [LUMIERE, { ...LUMIERE, id: 13, nom: null, allumee: false }],
      },
    ],
  ])(
    '%s : absent se lit null, et le détail une seule fois',
    async (module, empreinte, etat, detail) => {
      expect((await lire(`${module}/dev`)).body).toMatchObject({
        installation: 'inconnu',
        etat: null,
        empreinte: null,
        detail: null,
      });
      await echanger();
      expect((await lire(`${module}/dev`)).body).toEqual({
        enLigne: true,
        derniereNouvelle: NOMBRE,
        installation: 'oui',
        versionPlugin: '1.0.0',
        retardMs: 0,
        etatA: NOMBRE,
        etat,
        empreinte,
        detail,
        ordres: [],
      });
      expect(
        (await lire(`${module}/dev?empreinte=${empreinte}`)).body,
      ).toMatchObject({ empreinte, detail: null, etat });
      expect((await lire(module)).body).toMatchObject({
        raison: null,
        serveurs: [{ id: 'dev', enLigne: true, installation: 'oui' }],
      });
      await lire(`${module}/prod`).expect(404);
    },
  );

  // ─────────── Ordres ───────────

  const POSER_ZONE = {
    monde: 'world',
    x: 0,
    z: -45,
    rayon: 150,
    type: 'sable',
    intensite: 80,
  };
  const ENDROIT = { type: 'endroit', monde: 'world', x: 120, z: 0 };

  it.each<[string, object, string, object?]>([
    [
      'carte/dessiner',
      { monde: 'world', x: 120, z: -45, rayon: 256 },
      'Dessiner la carte de world : 256 blocs autour de 120, -45',
    ],
    ['carte/arreter', {}, 'Arrêter le dessin de la carte'],
    [
      'meteo/poser',
      POSER_ZONE,
      'Poser une zone de météo : vent de sable, 80 %, sans fin, rayon 150, dans world, x 0, z -45',
    ],
    [
      'meteo/poser',
      { ...POSER_ZONE, dureeMin: 30, nom: 'L’été' },
      'Poser une zone de météo : vent de sable, 80 %, pendant 30 min, rayon 150, dans world, x 0, z -45, nommée « L’été »',
    ],
    [
      'meteo/modifier',
      { id: 1, type: 'blizzard', dureeMin: null, nom: null },
      'Modifier la zone n°1 « Désert » : blizzard, sans fin, sans nom',
    ],
    ['meteo/retirer', { id: 2 }, 'Retirer la zone n°2'],
    [
      'meteo/globale',
      { type: 'clair', intensite: 'x' },
      'Météo de tout le serveur : clair, sans fin',
      { type: 'clair', dureeMin: null },
    ],
    [
      'meteo/monde',
      { monde: 'world', type: 'pluie', intensite: 55, dureeMin: 30 },
      'Météo du monde world : pluie, 55 %, pendant 30 min',
    ],
    [
      'meteo/monde',
      { monde: 'world', type: 'clair' },
      'Retirer la météo du monde world',
      { monde: 'world', type: 'clair', dureeMin: null },
    ],
    [
      'lumieres/poser',
      { lieu: { ...ENDROIT, y: null, hauteur: 3 }, niveau: 12, nom: 'Quai' },
      'Poser une lumière de niveau 12 « Quai » dans world, x 120, z 0',
    ],
    [
      'lumieres/modifier',
      { id: 12, niveau: 15, nom: null },
      'Modifier la lumière n°12 « Porte nord » : niveau 15, sans nom',
    ],
    [
      'lumieres/allumer',
      { ids: [13], allumee: false },
      'Éteindre la lumière n°13',
    ],
    [
      'lumieres/allumer',
      { ids: [12, 13], allumee: true },
      'Allumer 2 lumières',
    ],
    ['lumieres/retirer', { ids: [12, 13] }, 'Retirer 2 lumières'],
    ['lumieres/verifier', {}, 'Vérifier les lumières'],
  ])(
    '%s %j : au journal, chez le serveur, puis l’issue',
    async (chemin, corps, resume, donnees = corps) => {
      const [module, action] = chemin.split('/');
      await echanger();
      const res = await ordre(chemin, corps).expect(201);
      const { id, expireA } = res.body as { id: string; expireA: number };
      expect(res.body).toEqual({ id, action, expireA });
      expect(journal).toEqual([
        {
          actorId: user.sub,
          action: `${module}.${action}`,
          targetEntity: `${module}:dev`,
          metadata: { id, resume, donnees },
          source: 'panel',
        },
      ]);
      // Un champ à `undefined` fausserait le hachage du journal.
      expect(JSON.stringify(journal[0].metadata!.donnees)).toBe(
        JSON.stringify(donnees),
      );
      expect((await echanger()).ordres).toEqual([
        { id, module, action, donnees, acteur: 'Lea', expireA },
      ]);
      await echanger(undefined, [{ id, etat: 'refusee', detail: 'Non.' }]);
      const { ordres } = (await lire(`${module}/dev/ordres`)).body as VueCarte;
      expect(ordres).toEqual([
        {
          id,
          action,
          resume,
          acteur: 'Lea',
          t: NOMBRE,
          etat: 'refusee',
          detail: 'Non.',
        },
      ]);
      expect(journal[1]).toMatchObject({ action: `${module}.issue` });
    },
  );

  it('lumière près d’un joueur : son pseudo au journal, rien d’autre que son identifiant au jeu', async () => {
    await echanger();
    const lieu = { type: 'joueur', uuid: JOUEUR, monde: { non: 'contrôlé' } };
    await ordre('lumieres/poser', { lieu, niveau: 9 }).expect(201);
    const donnees = { lieu: { type: 'joueur', uuid: JOUEUR }, niveau: 9 };
    expect(journal[0].metadata).toEqual({
      id: TEXTE,
      resume: 'Poser une lumière de niveau 9 près de Hinata',
      donnees,
      pseudo: 'Hinata',
    });
    expect((await echanger()).ordres[0].donnees).toEqual(donnees);
  });

  it('formes et bornes : 400, avec les phrases du jeu', async () => {
    await echanger();
    for (const [chemin, corps, phrase] of [
      [
        'carte/dessiner',
        { monde: 'world', x: 0, z: 0, rayon: 2000 },
        'rayon : de 64 à 1024.',
      ],
      ['meteo/poser', { ...POSER_ZONE, rayon: 7 }, 'rayon : de 8 à 2000.'],
      [
        'meteo/poser',
        { ...POSER_ZONE, type: 'clair' },
        'type : pluie, sable, brume, blizzard, tempetesable.',
      ],
      [
        'meteo/poser',
        { ...POSER_ZONE, dureeMin: 0 },
        'dureeMin : de 1 à 10080.',
      ],
      [
        'meteo/poser',
        { ...POSER_ZONE, nom: 'Fête 🎉' },
        'nom : 32 caractères au plus : lettres latines, chiffres, ponctuation.',
      ],
      ['meteo/modifier', { id: 1, x: null }, 'x : de -30000000 à 30000000.'],
      ['meteo/retirer', {}, 'id : de 1 à 2147483647.'],
      ['meteo/globale', { type: 'pluie' }, 'intensite : de 1 à 100.'],
      [
        'meteo/monde',
        { type: 'clair' },
        'monde : 1 à 128 caractères attendus.',
      ],
      ['lumieres/poser', { niveau: 3 }, 'lieu : joueur ou endroit attendu.'],
      ['lumieres/poser', { lieu: ENDROIT, niveau: 16 }, 'niveau : de 1 à 15.'],
      [
        'lumieres/poser',
        { lieu: { ...ENDROIT, hauteur: 33 }, niveau: 3 },
        'lieu.hauteur : de 1 à 32.',
      ],
      [
        'lumieres/poser',
        { lieu: { type: 'joueur', uuid: 'x' }, niveau: 3 },
        'lieu.uuid : joueur attendu.',
      ],
      ['lumieres/modifier', { id: 1, niveau: null }, 'niveau : de 1 à 15.'],
      ['lumieres/retirer', { ids: [] }, 'ids : de 1 à 200 numéros.'],
      ['lumieres/retirer', { ids: [1, '2'] }, 'ids : de 1 à 200 numéros.'],
      ['lumieres/allumer', { ids: [1] }, 'allumee : vrai ou faux attendu.'],
    ] as const) {
      const res = await ordre(chemin, corps).expect(400);
      expect((res.body as { message: string[] }).message).toEqual([phrase]);
    }
    expect(journal).toEqual([]);
  });

  it('droits et double authentification : exigés par chaque ordre, jamais pour regarder', async () => {
    await echanger();
    const essayer = async () => {
      const statuts = [
        await lire('carte/dev'),
        await lire('meteo/dev'),
        await lire('lumieres/dev'),
        await ordre('carte/arreter'),
        await ordre('meteo/retirer', { id: 1 }),
        await ordre('lumieres/verifier'),
      ];
      return statuts.map((r) => r.status);
    };
    for (const [role, attendu] of [
      [Role.HELPER, [403, 403, 403, 403, 403, 403]],
      [Role.BUILDER, [200, 200, 200, 403, 403, 201]],
      [Role.ANIMATEUR, [200, 200, 200, 403, 201, 201]],
      [Role.GAME_DESIGNER, [200, 200, 200, 403, 403, 403]],
      [Role.DEVELOPPEUR, [200, 200, 200, 201, 403, 403]],
      [Role.MODERATOR, [200, 200, 200, 403, 201, 201]],
      [Role.RESPONSABLE, [200, 200, 200, 201, 201, 201]],
    ] as const) {
      user.role = role;
      expect(await essayer()).toEqual(attendu);
    }
    user.mfa = false;
    journal.length = 0;
    expect(await essayer()).toEqual([200, 200, 200, 403, 403, 403]);
    expect((await ordre('lumieres/verifier')).body).toMatchObject({
      code: 'DOUBLE_AUTH_REQUISE',
      raison: 'a_refaire',
    });
    expect(journal).toEqual([]);
  });
});
