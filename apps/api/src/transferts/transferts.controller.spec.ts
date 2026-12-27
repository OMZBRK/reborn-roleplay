/* eslint-disable @typescript-eslint/no-unsafe-assignment, @typescript-eslint/no-unsafe-member-access, @typescript-eslint/no-unsafe-return -- base Prisma simulée en mémoire, typée librement */
import {
  type ExecutionContext,
  type INestApplication,
  Logger,
} from '@nestjs/common';
import { Test } from '@nestjs/testing';
import { Role, TransfertEtat } from '@prisma/client';
import { json } from 'express';
import { createHash, randomUUID } from 'node:crypto';
import { existsSync, mkdtempSync, rmSync } from 'node:fs';
import {
  type FileHandle,
  mkdir,
  readdir,
  readFile,
  utimes,
  writeFile,
} from 'node:fs/promises';
import {
  type ClientRequest,
  request as requeteHttp,
  type Server,
  type ServerResponse,
} from 'node:http';
import type { AddressInfo } from 'node:net';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import request from 'supertest';
import type { App } from 'supertest/types';
import type { LogInput } from '../audit/audit.service';
import type { RequestUser } from '../auth/current-user.decorator';
import { JwtAuthGuard } from '../auth/jwt-auth.guard';
import { RebornValidationPipe } from '../common/pipes/validation.pipe';
import { JournalServeurs } from '../pont/pont.journal';
import { PrismaService } from '../prisma/prisma.service';
import type { TransfertPayload } from '../webhooks/webhooks.service';
import { WebhooksService } from '../webhooks/webhooks.service';
import {
  DISQUE_LIBRE_MIN,
  INACTIF_MS,
  JOUR_MS,
  LIMITES,
} from './transferts.config';
import { TransfertsController } from './transferts.controller';
import { type Envoi, TransfertsService } from './transferts.service';

// Bout à bout, par HTTP et sur un vrai dossier : les octets passent en flux.
// La base est simulée en mémoire ; chaque accès rend la main à la boucle
// d'événements, deux requêtes simultanées s'entrelacent donc pour de vrai.

type Ligne = Record<string, any>;

/** Lit un `where` de Prisma (la partie utilisée ici) sur une ligne jointe. */
function vaut(v: any, attendu: any): boolean {
  if (attendu === undefined) return true;
  if (attendu instanceof Date) return +v === +attendu;
  if (attendu === null || typeof attendu !== 'object') return v === attendu;
  return Object.entries(attendu as Ligne).every(([k, x]) => {
    const liste = (Array.isArray(v) ? v : []) as unknown[];
    switch (k) {
      case 'AND':
        return (x as unknown[]).every((y) => vaut(v, y));
      case 'OR':
        return (x as unknown[]).some((y) => vaut(v, y));
      case 'NOT':
      case 'not':
        return !vaut(v, x);
      case 'in':
        return (x as unknown[]).includes(v);
      case 'has':
        return liste.includes(x);
      case 'some':
        return liste.some((e) => vaut(e, x));
      case 'every':
        return liste.every((e) => vaut(e, x));
      case 'lt':
        return v !== null && v < x;
      case 'lte':
        return v !== null && v <= x;
      case 'gt':
        return v !== null && v > x;
      default:
        return vaut((v as Ligne)[k], x);
    }
  });
}

function creerBase(users: Ligne[]) {
  const db = {
    users,
    transferts: [] as Ligne[],
    fichiers: [] as Ligne[],
    destinataires: [] as Ligne[],
  };
  const compte = (id: string) => db.users.find((u) => u.id === id)!;
  const joindre: Record<keyof typeof db, (l: Ligne) => Ligne> = {
    users: (u) => ({ ...u }),
    transferts: (t) => ({
      ...t,
      expediteur: compte(t.expediteurId as string),
      fichiers: db.fichiers.filter((f) => f.transfertId === t.id),
      destinataires: db.destinataires
        .filter((d) => d.transfertId === t.id)
        .map((d) => ({ ...d, user: { ...compte(d.userId as string) } })),
    }),
    fichiers: (f) => ({
      ...f,
      transfert: joindre.transferts(
        db.transferts.find((t) => t.id === f.transfertId)!,
      ),
    }),
    destinataires: (d) => ({
      ...d,
      transfert: { ...db.transferts.find((t) => t.id === d.transfertId) },
    }),
  };
  const laisserLaMain = () => new Promise<void>((r) => setImmediate(r));

  const table = (nom: keyof typeof db) => {
    const chercher = async ({ where, orderBy }: Ligne) => {
      await laisserLaMain();
      const lignes = db[nom]
        .map((l) => [l, joindre[nom](l)] as const)
        .filter(([, jointe]) => vaut(jointe, where));
      if (orderBy)
        lignes.sort(([a], [b]) => +(b.envoyeLe ?? 0) - +(a.envoyeLe ?? 0));
      return lignes;
    };
    return {
      findMany: async (q: Ligne) => (await chercher(q)).map(([, j]) => j),
      findFirst: async (q: Ligne) => (await chercher(q))[0]?.[1] ?? null,
      findUnique: async (q: Ligne) => (await chercher(q))[0]?.[1] ?? null,
      count: async (q: Ligne) => (await chercher(q)).length,
      updateMany: async ({ where, data }: Ligne) => {
        const lignes = await chercher({ where });
        for (const [l] of lignes)
          for (const [k, x] of Object.entries(data as Ligne)) {
            const ajout = (x as Ligne | null)?.push as unknown;
            l[k] = ajout ? [...(l[k] as unknown[]), ajout] : (x as unknown);
          }
        return { count: lignes.length };
      },
    };
  };
  let file = Promise.resolve<unknown>(undefined);
  const prisma = {
    user: table('users'),
    transfertFichier: table('fichiers'),
    transfertDestinataire: table('destinataires'),
    transfert: {
      ...table('transferts'),
      create: async ({ data }: Ligne) => {
        await laisserLaMain();
        const { fichiers, destinataires, ...reste } = data as Ligne;
        const id = randomUUID();
        const t = {
          id,
          etat: TransfertEtat.PREPARATION,
          fin: null,
          envoyeLe: null,
          expireLe: null,
          effaceLe: null,
          createdAt: new Date(),
          ...reste,
        };
        db.transferts.push(t);
        for (const f of fichiers.create as Ligne[])
          db.fichiers.push({
            id: randomUUID(),
            transfertId: id,
            sha256: null,
            recuLe: null,
            ...f,
          });
        for (const d of destinataires.create as Ligne[])
          db.destinataires.push({
            transfertId: id,
            telecharges: [],
            telechargeLe: null,
            confirmeLe: null,
            ...d,
          });
        return joindre.transferts(t);
      },
    },
    $executeRaw: () => Promise.resolve(0),
    /** La ligne d'un envoi : sans le verrou, rien ne garantirait l'ordre en vrai. */
    $queryRaw: async (sql: TemplateStringsArray, id: string) => {
      if (!sql.join('').includes('FOR UPDATE')) throw new Error('sans verrou');
      await laisserLaMain();
      return db.transferts.filter((t) => t.id === id).map((t) => ({ ...t }));
    },
    /** L'une après l'autre : ce que fait le verrou pris dans la transaction. */
    $transaction: (fn: (tx: unknown) => Promise<unknown>) => {
      const suite = file.then(() => fn(prisma));
      file = suite.catch(() => undefined);
      return suite;
    },
  };
  return { db, prisma };
}

const PNG = Buffer.concat([
  Buffer.from('\x89PNG\r\n\x1a\n', 'latin1'),
  Buffer.alloc(300_000, 7),
]);
const MODELE = Buffer.from('{"meta":{"format_version":"4.10"}}');
const JAR = Buffer.from('PK\x03\x04 un petit jar', 'latin1');
const EPEE = { nom: 'épée.bbmodel', octets: MODELE };
const TEXTURE = { nom: 'texture.png', octets: PNG };

describe('Transferts (HTTP, vrai dossier)', () => {
  let app: INestApplication<App>;
  let racine: string;
  let base: ReturnType<typeof creerBase>;
  let service: TransfertsService;
  let libre: jest.SpyInstance;
  let user: RequestUser;
  const journal: LogInput[] = [];
  const mps: TransfertPayload[] = [];

  const compte = (pseudo: string, role: Role, plus: Ligne = {}) => ({
    id: randomUUID(),
    minecraftUsername: pseudo,
    role,
    banned: false,
    minecraftUuid: randomUUID(),
    discordUserId: `d-${pseudo}`,
    twoFactorEnabled: true,
    ...plus,
  });
  let lea: Ligne;
  let tom: Ligne;
  let zoe: Ligne;
  let chef: Ligne;
  let joueur: Ligne;
  let banni: Ligne;
  let gris: Ligne;

  /** Les requêtes suivantes partent de ce compte. */
  const je = (u: Ligne, mfa = true) => {
    user = { sub: u.id as string, uuid: 'x', role: u.role as Role, mfa };
  };
  /** Le compte voyage dans un en-tête : deux requêtes simultanées ne se mélangent pas. */
  const entete = () => ({ 'x-test-user': JSON.stringify(user) });
  const url = (suite = '') => `/v1/admin/transferts${suite}`;
  const lire = (suite = '') =>
    request(app.getHttpServer()).get(url(suite)).set(entete());
  const poster = (suite = '', corps?: object) =>
    request(app.getHttpServer()).post(url(suite)).set(entete()).send(corps);
  const retirer = (id: string) =>
    request(app.getHttpServer())
      .delete(url(`/${id}`))
      .set(entete());
  const messageDe = async (envoi: request.Test) =>
    ((await envoi).body as { message: string }).message;

  type Local = { nom: string; octets: Buffer };
  const annoncer = (fichiers: Local[], a: Ligne[] | 'equipe', plus = {}) =>
    poster('', {
      ...(a === 'equipe'
        ? { equipe: true }
        : { destinataires: a.map((u) => u.id as string) }),
      fichiers: fichiers.map((f) => ({ nom: f.nom, taille: f.octets.length })),
      ...plus,
    });
  const deposer = (t: Envoi, i: number, octets: Buffer) =>
    poster(`/${t.id}/fichiers/${t.fichiers[i].id}`)
      .set('Content-Type', 'application/octet-stream')
      .send(octets);
  /** Un envoi complet, de `user` vers `a`. */
  async function envoyer(
    a: Ligne[] | 'equipe',
    fichiers: Local[] = [EPEE, TEXTURE],
  ): Promise<Envoi> {
    const t = (await annoncer(fichiers, a).expect(201)).body as Envoi;
    for (const [i, f] of fichiers.entries())
      await deposer(t, i, f.octets).expect(201);
    return (await poster(`/${t.id}/envoyer`).expect(200)).body as Envoi;
  }
  const telecharger = (t: Envoi, i: number) =>
    lire(`/${t.id}/fichiers/${t.fichiers[i].id}`).buffer(true);
  async function toutTelecharger(t: Envoi) {
    for (const i of t.fichiers.keys()) await telecharger(t, i).expect(200);
    // Noté juste après le dernier octet : laisse finir l'écriture.
    await jusqua(() =>
      base.db.destinataires.some(
        (d) =>
          d.transfertId === t.id && d.userId === user.sub && d.telechargeLe,
      ),
    );
  }
  const dossier = () => join(racine, '.transferts');
  const surDisque = () => readdir(dossier());
  const enBase = (t: Envoi) => base.db.transferts.find((x) => x.id === t.id)!;

  async function jusqua(vrai: () => boolean | Promise<boolean>) {
    for (let i = 0; i < 200; i++) {
      if (await vrai()) return;
      await new Promise((r) => setTimeout(r, 10));
    }
    throw new Error('rien vu après 2 s');
  }

  beforeEach(async () => {
    for (const niveau of ['log', 'warn', 'error'] as const)
      jest.spyOn(Logger.prototype, niveau).mockImplementation(() => undefined);
    journal.length = 0;
    mps.length = 0;
    lea = compte('Lea', Role.MODELISATEUR);
    tom = compte('Tom', Role.DEVELOPPEUR);
    zoe = compte('Zoe', Role.BUILDER, { discordUserId: null });
    chef = compte('Chef', Role.ADMIN);
    joueur = compte('Joueur', Role.WHITELISTED);
    banni = compte('Banni', Role.MODERATOR, { banned: true });
    gris = compte('Gris', Role.TESTEUR);
    base = creerBase([lea, tom, zoe, chef, joueur, banni, gris]);
    racine = mkdtempSync(join(tmpdir(), 'reborn-transferts-'));
    process.env.REBORN_UPLOAD_DIR = racine;
    const moduleRef = await Test.createTestingModule({
      controllers: [TransfertsController],
      providers: [
        TransfertsService,
        { provide: PrismaService, useValue: base.prisma },
        {
          provide: JournalServeurs,
          useValue: { noter: (e: LogInput) => journal.push(e) },
        },
        {
          provide: WebhooksService,
          useValue: {
            transfert: (p: TransfertPayload) => Promise.resolve(mps.push(p)),
          },
        },
      ],
    })
      .overrideGuard(JwtAuthGuard)
      .useValue({
        canActivate: (ctx: ExecutionContext) => {
          const req = ctx.switchToHttp().getRequest<{
            user: RequestUser;
            headers: Record<string, string>;
          }>();
          req.user = JSON.parse(req.headers['x-test-user']) as RequestUser;
          return true;
        },
      })
      .compile();
    app = moduleRef.createNestApplication<INestApplication<App>>({
      bodyParser: false,
    });
    app.use(json({ limit: '1mb' }));
    app.setGlobalPrefix('v1');
    app.useGlobalPipes(new RebornValidationPipe());
    await app.listen(0);
    service = app.get(TransfertsService);
    libre = jest
      .spyOn(
        service as unknown as { placeLibre(): Promise<number> },
        'placeLibre',
      )
      .mockResolvedValue(4 * DISQUE_LIBRE_MIN);
    je(lea);
  });

  afterEach(async () => {
    // Un dépôt coupé garde sa connexion ouverte jusqu'au délai de Node.
    (app.getHttpServer() as unknown as Server).closeAllConnections();
    await app.close();
    jest.restoreAllMocks();
    delete process.env.REBORN_UPLOAD_DIR;
    rmSync(racine, { recursive: true, force: true });
  });

  // ─────────── Parcours ───────────

  it('envoi, MP, téléchargement, confirmations : le dernier efface, l’historique reste', async () => {
    const cree = (
      await annoncer([EPEE, TEXTURE], [tom, zoe], { message: ' Pour la V2 ' })
    ).body as Envoi;
    expect(cree).toMatchObject({
      etat: 'PREPARATION',
      message: 'Pour la V2',
      equipe: false,
      expediteur: { id: lea.id, pseudo: 'Lea', grade: 'MODELISATEUR' },
      // Dans l'ordre de la demande : le panel y retrouve ses fichiers.
      fichiers: [
        { nom: 'épée.bbmodel', sha256: null },
        { nom: 'texture.png', taille: PNG.length },
      ],
      moi: null,
    });
    // Invisible tant que ce n'est pas parti, mais la place est prise.
    expect((await lire()).body).toMatchObject({
      envoyes: [],
      utilise: PNG.length + MODELE.length,
      limites: { fichierMax: 104_857_600, jarAvecDoubleAuth: true },
    });

    const recu = (await deposer(cree, 0, MODELE).expect(201)).body as unknown;
    expect(recu).toEqual({
      id: cree.fichiers[0].id,
      nom: 'épée.bbmodel',
      taille: MODELE.length,
      sha256: createHash('sha256').update(MODELE).digest('hex'),
    });
    expect(await messageDe(poster(`/${cree.id}/envoyer`).expect(409))).toBe(
      'Il manque un fichier. Renvoie-le avant de terminer.',
    );
    await deposer(cree, 1, PNG).expect(201);
    const t = (await poster(`/${cree.id}/envoyer`).expect(200)).body as Envoi;
    expect(t.etat).toBe('DISPONIBLE');
    expect(+new Date(t.expireLe!) - +new Date(t.envoyeLe!)).toBe(7 * JOUR_MS);
    await poster(`/${t.id}/envoyer`).expect(409);
    await deposer(t, 0, MODELE).expect(409);

    // Zoe n'a pas de Discord lié.
    expect(mps).toEqual([
      {
        discordUserId: 'd-Tom',
        fromPseudo: 'Lea',
        fichiers: ['épée.bbmodel', 'texture.png'],
        expireLe: t.expireLe,
      },
    ]);

    je(tom);
    expect((await lire('/compteur')).body).toEqual({
      aRecuperer: 1,
      bientot: 0,
    });
    expect(await messageDe(poster(`/${t.id}/confirmer`).expect(409))).toBe(
      'Télécharge d’abord chaque fichier jusqu’au bout.',
    );
    const lu = await telecharger(t, 1).expect(200);
    expect(PNG.equals(lu.body as Buffer)).toBe(true);
    expect(lu.headers).toMatchObject({
      'content-type': 'application/octet-stream',
      'content-length': String(PNG.length),
      'cache-control': 'no-store',
      'x-content-type-options': 'nosniff',
      'content-disposition': 'attachment; filename="texture.png"',
    });
    // Un seul des deux fichiers : toujours refusé.
    await poster(`/${t.id}/confirmer`).expect(409);
    await toutTelecharger(t);
    expect((await telecharger(t, 0)).headers['content-disposition']).toContain(
      'filename="épée.bbmodel"',
    );
    const vu = ((await lire()).body as { recus: Envoi[] }).recus[0];
    expect(vu.moi!.telecharges.sort()).toEqual(
      t.fichiers.map((f) => f.id).sort(),
    );
    expect((await poster(`/${t.id}/confirmer`).expect(200)).body).toMatchObject(
      {
        etat: 'DISPONIBLE',
        moi: { confirmeLe: expect.any(String) as string },
      },
    );
    expect((await lire('/compteur')).body).toEqual({
      aRecuperer: 0,
      bientot: 0,
    });
    expect(await surDisque()).toHaveLength(2);

    je(zoe);
    await toutTelecharger(t);
    expect((await poster(`/${t.id}/confirmer`).expect(200)).body).toMatchObject(
      { etat: 'EFFACE', fin: 'RECUPERE' },
    );
    expect(await surDisque()).toEqual([]);
    // Un second clic ne casse rien.
    await poster(`/${t.id}/confirmer`).expect(200);
    await telecharger(t, 0).expect(404);

    je(lea);
    expect((await lire()).body).toMatchObject({
      utilise: 0,
      envoyes: [{ id: t.id, etat: 'EFFACE', fin: 'RECUPERE' }],
    });
    expect(journal.map((e) => [e.action, e.source, e.actorId])).toEqual([
      ['transfert.envoi', 'panel', lea.id],
      ['transfert.effacement', 'system', lea.id],
    ]);
    // Le journal s'ouvre à des grades qui ne voient pas les envois des autres.
    const poids = { fichiers: 2, taille: PNG.length + MODELE.length };
    expect(journal.map((e) => e.metadata)).toEqual([
      { ...poids, equipe: false, destinataires: 2 },
      { ...poids, cause: 'RECUPERE' },
    ]);
  });

  it('deux confirmations au même instant : effacé une fois, noté une fois', async () => {
    const t = await envoyer([tom, zoe]);
    for (const u of [tom, zoe]) {
      je(u);
      await toutTelecharger(t);
    }
    je(tom);
    const a = poster(`/${t.id}/confirmer`).expect(200);
    je(zoe);
    const b = poster(`/${t.id}/confirmer`).expect(200);
    await Promise.all([a, b]);
    expect(enBase(t)).toMatchObject({ etat: 'EFFACE', fin: 'RECUPERE' });
    expect(await surDisque()).toEqual([]);
    expect(
      journal.filter((e) => e.action === 'transfert.effacement'),
    ).toHaveLength(1);
  });

  it('toute l’équipe : tout le staff télécharge, sans MP, pastille ni confirmation', async () => {
    const t = await envoyer('equipe');
    expect(mps).toEqual([]);
    je(gris);
    expect((await lire()).body).toMatchObject({
      recus: [{ id: t.id, equipe: true, destinataires: [], moi: null }],
    });
    expect((await lire('/compteur')).body).toMatchObject({ aRecuperer: 0 });
    await telecharger(t, 0).expect(200);
    await poster(`/${t.id}/confirmer`).expect(404);
    await service.purger();
    expect(enBase(t).etat).toBe('DISPONIBLE');
  });

  // ─────────── Refus à la création ───────────

  it('types, noms, plafonds et destinataires refusés, avec une phrase', async () => {
    const refus = (fichiers: Local[], a: Ligne[] | 'equipe', plus = {}) =>
      messageDe(annoncer(fichiers, a, plus).expect(400));
    const exe = { nom: 'jeu\u202egnp.exe', octets: MODELE };
    expect(await refus([exe], [tom])).toBe(
      '« jeugnp.exe » : ce type de fichier n’est pas accepté.',
    );
    expect(await refus([], [tom])).toBe('Ajoute au moins un fichier.');
    expect(await refus([EPEE], [])).toBe('Choisis au moins un destinataire.');
    expect(await refus([EPEE], [tom, lea])).toBe(
      'Tu ne peux pas t’envoyer des fichiers à toi-même.',
    );
    for (const u of [joueur, banni])
      expect(await refus([EPEE], [tom, u])).toBe(
        'Un destinataire ne fait plus partie de l’équipe. Recharge la page.',
      );
    expect(await refus([EPEE], [tom], { equipe: true })).toBe(
      'Choisis des destinataires ou toute l’équipe, pas les deux.',
    );
    expect(await refus([EPEE], [tom], { message: 'x'.repeat(501) })).toBe(
      'Message trop long : 500 caractères au plus.',
    );
    await annoncer([EPEE], [tom], { fichiers: 'x' }).expect(400);
    expect(base.db.transferts).toEqual([]);
  });

  it('jar : seulement depuis une session à double authentification, refus au journal', async () => {
    const mod = { nom: 'reborn-hud.jar', octets: JAR };
    const t = (await annoncer([mod], [tom]).expect(201)).body as Envoi;
    je(lea, false);
    for (const essai of [annoncer([mod], [tom]), deposer(t, 0, JAR)])
      expect((await essai.expect(403)).body).toMatchObject({
        code: 'DOUBLE_AUTH_REQUISE',
        raison: 'a_refaire',
      });
    expect(journal.map((e) => [e.action, e.metadata])).toEqual(
      Array(2).fill([
        'transfert.jar.refus',
        { fichiers: ['reborn-hud.jar'], raison: 'a_refaire' },
      ]),
    );
    await annoncer([EPEE], [tom]).expect(201);
    je(lea);
    await deposer(t, 0, JAR).expect(201);
  });

  it('cadence : 30 créations par heure et par compte, celles d’un .jar refusé comprises', async () => {
    const mod = { nom: 'reborn-hud.jar', octets: JAR };
    je(lea, false);
    for (let i = 0; i < 15; i++) {
      await annoncer([EPEE], [tom]).expect(201);
      await annoncer([mod], [tom]).expect(403);
    }
    for (const f of [EPEE, mod])
      expect(await messageDe(annoncer([f], [tom]).expect(429))).toMatch(
        /^30 envois par heure au plus : réessaie dans \d+ s\.$/,
      );
    expect(journal).toHaveLength(15);
    je(tom);
    await annoncer([EPEE], [lea]).expect(201);
  });

  it('MP : 3 par heure au même destinataire, la pastille compte tout', async () => {
    for (let i = 0; i < 5; i++) await envoyer([tom, gris], [EPEE]);
    je(chef);
    await envoyer([tom], [EPEE]);
    const recus = (de: string, a: string) =>
      mps.filter((p) => p.fromPseudo === de && p.discordUserId === a).length;
    await jusqua(() => recus('Chef', 'd-Tom') === 1);
    expect([recus('Lea', 'd-Tom'), recus('Lea', 'd-Gris')]).toEqual([3, 3]);
    je(tom);
    expect((await lire('/compteur')).body).toMatchObject({ aRecuperer: 6 });
  });

  it('quotas : 1 Go par personne, 5 Go en tout, préparations comprises, même à deux d’un coup', async () => {
    const gros = (n: number) => ({
      fichiers: Array.from({ length: n }, (_, i) => ({
        nom: `${i}.zip`,
        taille: LIMITES.fichierMax,
      })),
    });
    for (let i = 0; i < 3; i++) await annoncer([], [tom], gros(3)).expect(201);
    // Il reste 124 Mo : une seule des deux passe.
    const deux = await Promise.all([
      annoncer([], [tom], gros(1)),
      annoncer([], [tom], gros(1)),
    ]);
    expect(deux.map((r) => r.status).sort()).toEqual([201, 409]);
    expect(await messageDe(annoncer([], [tom], gros(1)).expect(409))).toMatch(
      /^Tu as déjà 1000 Mo en cours, pour 1 Go au plus\./,
    );
    je(zoe);
    await annoncer([], [tom], gros(3)).expect(201);
    // Le reste de l'équipe a presque tout pris.
    base.db.fichiers.push({
      id: 'x',
      transfertId: base.db.transferts[0].id,
      taille: 4 * LIMITES.personneMax,
    });
    expect(await messageDe(annoncer([], [tom], gros(1)).expect(409))).toMatch(
      /^L’espace de transfert est plein/,
    );
  });

  it('disque presque plein : refusé à la création et au dépôt', async () => {
    const t = (await annoncer([EPEE], [tom]).expect(201)).body as Envoi;
    libre.mockResolvedValue(DISQUE_LIBRE_MIN);
    const plein = /^L’espace de transfert est plein/;
    expect(await messageDe(annoncer([EPEE], [tom]).expect(409))).toMatch(plein);
    // 503 : le panel garde l'envoi et propose de réessayer.
    expect(await messageDe(deposer(t, 0, MODELE).expect(503))).toMatch(plein);
    expect(await surDisque()).toEqual([]);
  });

  it('réserve de disque : les fichiers attendus et les dépôts simultanés comptent', async () => {
    const t = (await annoncer([TEXTURE, TEXTURE, TEXTURE], [tom]))
      .body as Envoi;
    // De la place pour un fichier et demi.
    const place = DISQUE_LIBRE_MIN + 1.5 * PNG.length;
    let mesures = 0;
    const toutes = new Promise<void>((suite) =>
      libre.mockImplementation(async () => {
        if (++mesures === 3) suite();
        await toutes;
        return place;
      }),
    );
    const codes = await Promise.all(
      [0, 1, 2].map((i) => brut(t, {}, (req) => req.end(PNG), i)),
    );
    expect(codes.sort()).toEqual([201, 503, 503]);
    // Les deux autres sont toujours attendus : leur place est promise.
    await annoncer([EPEE], [tom]).expect(409);
    await retirer(t.id).expect(200);
    await annoncer([TEXTURE], [tom]).expect(201);
    await annoncer([TEXTURE], [tom]).expect(409);
  });

  it('page fermée en route : la préparation inactive rend sa place à la suivante', async () => {
    const vieillir = (t: Envoi) =>
      (enBase(t).createdAt = new Date(Date.now() - INACTIF_MS - 1));
    const annoncee = async () =>
      (await annoncer([TEXTURE], [tom]).expect(201)).body as Envoi;
    const [oubliee, active, ouverte, recente] = [
      await annoncee(),
      await annoncee(),
      await annoncee(),
      await annoncee(),
    ];
    je(zoe);
    const dUneAutre = await annoncee();
    je(lea);
    for (const t of [oubliee, active, ouverte, dUneAutre]) vieillir(t);
    // Un dépôt vient de finir, un autre est en cours.
    await deposer(active, 0, PNG).expect(201);
    void brut(ouverte, { 'Content-Length': PNG.length }, (req) =>
      req.write(PNG.subarray(0, 100_000)),
    );
    await jusqua(() =>
      existsSync(join(dossier(), `${ouverte.fichiers[0].id}.part`)),
    );

    await annoncee();
    expect(enBase(oubliee)).toMatchObject({ etat: 'EFFACE', fin: 'ABANDONNE' });
    for (const t of [active, ouverte, recente, dUneAutre])
      expect(enBase(t).etat).toBe('PREPARATION');
    expect((await lire()).body).toMatchObject({ utilise: 4 * PNG.length });
    await retirer(ouverte.id).expect(200);
  });

  // ─────────── Dépôt en flux ───────────

  /** Dépôt brut : `ecrire` envoie ce qu'il veut, puis coupe ou termine. */
  function brut(
    t: Envoi,
    entetes: Record<string, string | number>,
    ecrire: (req: ClientRequest) => void,
    i = 0,
  ): Promise<number | 'coupé'> {
    const { port } = (
      app.getHttpServer() as unknown as Server
    ).address() as AddressInfo;
    return new Promise((fin) => {
      const req = requeteHttp({
        port,
        method: 'POST',
        path: url(`/${t.id}/fichiers/${t.fichiers[i].id}`),
        headers: {
          ...entete(),
          'Content-Type': 'application/octet-stream',
          ...entetes,
        },
      });
      req.on('response', (res) => {
        fin(res.statusCode!);
        req.destroy();
      });
      req.on('error', () => fin('coupé'));
      ecrire(req);
    });
  }
  const recu = (t: Envoi) =>
    base.db.fichiers.find((f) => f.id === t.fichiers[0].id)!.recuLe as unknown;

  it('taille différente de l’annoncée : 400, rien sur le disque', async () => {
    const t = (await annoncer([TEXTURE], [tom])).body as Envoi;
    expect(await messageDe(deposer(t, 0, MODELE).expect(400))).toMatch(
      /^« texture\.png » a changé/,
    );
    // Sans Content-Length : compté en route.
    const morceaux = { 'Transfer-Encoding': 'chunked' };
    const court = PNG.subarray(0, 5000);
    expect(await brut(t, morceaux, (req) => req.end(court))).toBe(400);
    const long = Buffer.concat([PNG, MODELE]);
    expect(await brut(t, morceaux, (req) => req.end(long))).toBe(400);
    await jusqua(async () => (await surDisque()).length === 0);
    expect(recu(t)).toBeNull();
    await deposer(t, 0, PNG).expect(201);
    expect(await surDisque()).toEqual([t.fichiers[0].id]);
  });

  it('coupé en route : rien ne reste, puis le renvoi passe', async () => {
    const t = (await annoncer([TEXTURE], [tom])).body as Envoi;
    const part = join(dossier(), `${t.fichiers[0].id}.part`);
    const fin = brut(t, { 'Content-Length': PNG.length }, (req) => {
      req.write(PNG.subarray(0, 100_000));
      void jusqua(() => existsSync(part)).then(() => req.destroy());
    });
    expect(await fin).toBe('coupé');
    await jusqua(() => !existsSync(part));
    expect(await surDisque()).toEqual([]);
    await poster(`/${t.id}/envoyer`).expect(409);
    await deposer(t, 0, PNG).expect(201);
    await poster(`/${t.id}/envoyer`).expect(200);
  });

  it('renvoi pendant un dépôt resté ouvert : l’ancien est coupé, le nouveau gagne', async () => {
    const t = (await annoncer([TEXTURE], [tom])).body as Envoi;
    const part = join(dossier(), `${t.fichiers[0].id}.part`);
    const fige = brut(t, { 'Content-Length': PNG.length }, (req) =>
      req.write(PNG.subarray(0, 100_000)),
    );
    await jusqua(() => existsSync(part));
    await deposer(t, 0, PNG).expect(201);
    expect(await fige).toBe(503);
    const garde = await readFile(join(dossier(), t.fichiers[0].id));
    expect(PNG.equals(garde)).toBe(true);
    expect(recu(t)).toBeInstanceOf(Date);
  });

  it('retiré pendant le dépôt : coupé aussitôt, aucun octet ne reste', async () => {
    const t = (await annoncer([TEXTURE], [tom])).body as Envoi;
    const part = join(dossier(), `${t.fichiers[0].id}.part`);
    // Le reste du corps n'arrivera jamais.
    const depot = brut(t, { 'Content-Length': PNG.length }, (req) =>
      req.write(PNG.subarray(0, 100_000)),
    );
    await jusqua(() => existsSync(part));
    await retirer(t.id).expect(200);
    expect(await surDisque()).toEqual([]);
    expect(await depot).toBe(409);
  });

  it('retirer et déposer au même instant : aucun octet ne reste', async () => {
    for (let i = 0; i < 20; i++) {
      const t = (await annoncer([TEXTURE], [tom])).body as Envoi;
      const depot = brut(t, {}, (req) => req.end(PNG));
      // À chaque tour un peu plus tard : avant, pendant, après l'écriture.
      await new Promise((r) => setTimeout(r, i));
      await retirer(t.id).expect(200);
      expect([201, 409]).toContain(await depot);
      expect(await surDisque()).toEqual([]);
    }
  });

  it('envoyer et déposer au même instant : le fichier parti reste intact', async () => {
    const autre = Buffer.from(MODELE).reverse();
    const intact = async (t: Envoi, octets: Buffer) => {
      const garde = await readFile(join(dossier(), t.fichiers[0].id));
      expect(garde.equals(octets)).toBe(true);
    };
    // Le renvoi a vu l'envoi en préparation, puis l'envoi est parti.
    const t = (await annoncer([EPEE], [tom])).body as Envoi;
    await deposer(t, 0, MODELE).expect(201);
    libre.mockImplementationOnce(async () => {
      await poster(`/${t.id}/envoyer`).expect(200);
      return 4 * DISQUE_LIBRE_MIN;
    });
    await deposer(t, 0, autre).expect(409);
    await intact(t, MODELE);

    for (let i = 0; i < 20; i++) {
      const t = (await annoncer([EPEE], [tom])).body as Envoi;
      await deposer(t, 0, MODELE).expect(201);
      const [envoi, depot] = await Promise.all([
        poster(`/${t.id}/envoyer`),
        deposer(t, 0, autre),
      ]);
      // Le renvoi d'abord : il manque un fichier le temps de l'écrire, ou il part avec.
      expect([200, 409]).toContain(envoi.status);
      if (envoi.status === 409) expect(depot.status).toBe(201);
      await intact(t, depot.status === 201 ? autre : MODELE);
    }
  });

  it('panne d’écriture : 503 avec une phrase, le renvoi passe ensuite', async () => {
    const t = (await annoncer([EPEE], [tom])).body as Envoi;
    rmSync(dossier(), { recursive: true });
    expect(await messageDe(deposer(t, 0, MODELE).expect(503))).toBe(
      '« épée.bbmodel » n’a pas pu être reçu en entier. Réessaie dans un instant.',
    );
    libre.mockRejectedValueOnce(new Error('ENOENT'));
    await deposer(t, 0, MODELE).expect(503);
    await mkdir(dossier());
    await deposer(t, 0, MODELE).expect(201);
    await poster(`/${t.id}/envoyer`).expect(200);
  });

  it('contenu : programme renommé, faux png, mauvais type annoncé', async () => {
    const faux = { nom: 'sac.png', octets: Buffer.from('MZ un programme') };
    const jpg = { nom: 'photo.png', octets: Buffer.from('\xff\xd8 un jpg') };
    const t = (await annoncer([faux, jpg, EPEE], [tom])).body as Envoi;
    expect(await messageDe(deposer(t, 0, faux.octets).expect(400))).toBe(
      '« sac.png » est un programme : il n’est pas accepté.',
    );
    expect(await messageDe(deposer(t, 1, jpg.octets).expect(400))).toBe(
      '« photo.png » n’est pas un vrai fichier .png.',
    );
    await poster(`/${t.id}/fichiers/${t.fichiers[2].id}`)
      .set('Content-Type', 'application/json')
      .send(MODELE.toString())
      .expect(415);
    expect(await surDisque()).toEqual([]);
  });

  // ─────────── Téléchargement ───────────

  it('HEAD : rien n’est noté comme téléchargé', async () => {
    const t = await envoyer([tom], [EPEE]);
    je(tom);
    await request(app.getHttpServer())
      .head(url(`/${t.id}/fichiers/${t.fichiers[0].id}`))
      .set(entete())
      .expect(200);
    await poster(`/${t.id}/confirmer`).expect(409);
    expect(base.db.destinataires[0].telecharges).toEqual([]);
    expect(await surDisque()).toHaveLength(1);
  });

  it('parti avant l’ouverture du fichier : la poignée est refermée', async () => {
    const t = await envoyer([tom]);
    je(tom);
    const ouvrir = service.ouvrir.bind(service);
    let poignee: FileHandle | undefined;
    const lecture = telecharger(t, 1);
    jest.spyOn(service, 'ouvrir').mockImplementation(async (...args) => {
      const ouvert = await ouvrir(...args);
      lecture.abort();
      await coupee;
      poignee = ouvert.fichier;
      return ouvert;
    });
    const coupee = new Promise<void>((suite) =>
      (app.getHttpServer() as unknown as Server).once(
        'request',
        (_req, res: ServerResponse) => res.once('close', suite),
      ),
    );
    lecture.end(() => undefined);
    await jusqua(() => poignee?.fd === -1);
    expect(base.db.destinataires[0].telecharges).toEqual([]);
  });

  // ─────────── Qui voit quoi ───────────

  it('un autre membre du staff : introuvable partout ; un joueur : refusé', async () => {
    const t = await envoyer([tom]);
    je(gris);
    expect((await lire()).body).toMatchObject({ recus: [], envoyes: [] });
    await telecharger(t, 0).expect(404);
    await poster(`/${t.id}/confirmer`).expect(404);
    await poster(`/${t.id}/envoyer`).expect(404);
    await deposer(t, 0, MODELE).expect(404);
    await retirer(t.id).expect(404);
    // Un destinataire ne retire pas, et ne dépose rien dans l'envoi d'un autre.
    je(tom);
    await retirer(t.id).expect(404);
    await deposer(t, 0, MODELE).expect(404);
    // Un fichier d'un autre envoi, par un envoi que l'on voit.
    je(lea);
    const autre = await envoyer([zoe]);
    je(tom);
    await lire(`/${t.id}/fichiers/${autre.fichiers[0].id}`).expect(404);
    await lire(`/${t.id}/fichiers/..%2F..%2Fsecret`).expect(404);
    je(joueur);
    await lire().expect(403);
    await telecharger(t, 0).expect(403);
  });

  it('la direction voit tout et retire (au journal), sans pouvoir ouvrir', async () => {
    const t = await envoyer([tom]);
    expect((await lire()).body).not.toHaveProperty('autres');
    je(chef);
    expect((await lire()).body).toMatchObject({
      recus: [],
      autres: [{ id: t.id }],
      total: { utilise: PNG.length + MODELE.length, max: 5 * 1024 ** 3 },
    });
    await telecharger(t, 0).expect(404);
    // Deux clics d'un coup, puis un troisième : un seul retrait noté.
    await Promise.all([retirer(t.id).expect(200), retirer(t.id).expect(200)]);
    await retirer(t.id).expect(200, { ok: true });
    expect(enBase(t)).toMatchObject({ etat: 'EFFACE', fin: 'RETIRE' });
    expect(await surDisque()).toEqual([]);
    expect(journal.slice(1)).toMatchObject([
      {
        action: 'transfert.retrait',
        source: 'panel',
        actorId: chef.id,
        targetUserId: lea.id,
      },
    ]);
  });

  it('retrait par l’expéditeur : effacé ; une préparation annulée ne se montre pas', async () => {
    const t = await envoyer([tom]);
    await retirer(t.id).expect(200);
    const annule = (await annoncer([EPEE], [tom])).body as Envoi;
    await retirer(annule.id).expect(200);
    expect(enBase(annule).fin).toBe('ABANDONNE');
    const { envoyes } = (await lire()).body as { envoyes: Envoi[] };
    expect(envoyes.map((e) => [e.id, e.fin])).toEqual([[t.id, 'RETIRE']]);
    expect(journal.map((e) => e.action)).toEqual(['transfert.envoi']);
  });

  it('envoyer et retirer au même instant : un envoi parti est « retiré », jamais « abandonné »', async () => {
    for (let i = 0; i < 20; i++) {
      const t = (await annoncer([EPEE], [tom])).body as Envoi;
      await deposer(t, 0, MODELE).expect(201);
      const [envoi] = await Promise.all([
        poster(`/${t.id}/envoyer`),
        retirer(t.id).expect(200),
      ]);
      expect(enBase(t)).toMatchObject({
        etat: 'EFFACE',
        fin: envoi.status === 200 ? 'RETIRE' : 'ABANDONNE',
      });
      expect(await surDisque()).toEqual([]);
    }
  });

  it('un destinataire banni ou sorti de l’équipe n’est plus actif', async () => {
    await envoyer([tom, zoe, gris], [EPEE]);
    tom.banned = true;
    zoe.role = Role.PLAYER;
    const { envoyes } = (await lire()).body as { envoyes: Envoi[] };
    expect(envoyes[0].destinataires.map((d) => [d.pseudo, d.actif])).toEqual([
      ['Tom', false],
      ['Zoe', false],
      ['Gris', true],
    ]);
  });

  it('destinataires possibles : le staff non banni, sans moi, par rang puis pseudo', async () => {
    const liste = (await lire('/destinataires')).body as Ligne[];
    expect(liste.map((p) => [p.pseudo, p.grade, p.discord])).toEqual([
      ['Chef', 'ADMIN', true],
      ['Tom', 'DEVELOPPEUR', true],
      ['Zoe', 'BUILDER', false],
      ['Gris', 'TESTEUR', true],
    ]);
  });

  // ─────────── Purge ───────────

  it('purge : expirés, abandonnés, membre parti ; le reste ne bouge pas', async () => {
    const expire = await envoyer([tom], [EPEE]);
    enBase(expire).expireLe = new Date(Date.now() - 1);
    const reste = await envoyer([tom], [EPEE]);
    const quitte = await envoyer([tom, zoe], [EPEE]);
    const abandon = (await annoncer([EPEE], [tom])).body as Envoi;
    await deposer(abandon, 0, MODELE).expect(201);
    enBase(abandon).createdAt = new Date(Date.now() - JOUR_MS);
    const neuf = (await annoncer([EPEE], [tom])).body as Envoi;
    je(tom);
    expect((await lire('/compteur')).body).toEqual({
      aRecuperer: 3,
      bientot: 1,
    });
    await toutTelecharger(quitte);
    await poster(`/${quitte.id}/confirmer`).expect(200);
    expect(enBase(quitte).etat).toBe('DISPONIBLE');
    zoe.role = Role.PLAYER;

    expect(await service.purger()).toBe(3);
    expect(
      [expire, abandon, quitte, reste, neuf].map(
        (t) => enBase(t).fin as string,
      ),
    ).toEqual(['EXPIRE', 'ABANDONNE', 'RECUPERE', null, null]);
    expect(await surDisque()).toEqual([reste.fichiers[0].id]);
    expect(
      journal
        .filter((e) => e.source === 'system')
        .map((e) => e.metadata!.cause as string)
        .sort(),
    ).toEqual(['ABANDONNE', 'EXPIRE', 'RECUPERE']);
    expect(await service.purger()).toBe(0);

    // Trente jours plus tard, la ligne quitte les listes.
    enBase(expire).effaceLe = new Date(Date.now() - 31 * JOUR_MS);
    const { recus } = (await lire()).body as { recus: Envoi[] };
    expect(recus.map((e) => e.id).sort()).toEqual([reste.id, quitte.id].sort());
  });

  it('purge pendant le départ d’une vieille préparation : partie ou abandonnée, jamais les deux', async () => {
    for (let i = 0; i < 20; i++) {
      const t = (await annoncer([EPEE], [tom])).body as Envoi;
      await deposer(t, 0, MODELE).expect(201);
      enBase(t).createdAt = new Date(Date.now() - JOUR_MS);
      const [envoi] = await Promise.all([
        poster(`/${t.id}/envoyer`),
        service.purger(),
      ]);
      const parti = envoi.status === 200;
      expect(enBase(t).etat).toBe(parti ? 'DISPONIBLE' : 'EFFACE');
      expect(existsSync(join(dossier(), t.fichiers[0].id))).toBe(parti);
    }
  });

  it('purge : personne n’a confirmé et tous sont partis, l’envoi attend sa date', async () => {
    const t = await envoyer([tom], [EPEE]);
    tom.banned = true;
    expect(await service.purger()).toBe(0);
    expect(enBase(t).etat).toBe('DISPONIBLE');
  });

  it('purge : fichiers orphelins de plus d’une heure, et eux seuls', async () => {
    const t = await envoyer([tom], [EPEE]);
    const vieux = new Date(Date.now() - 2 * 60 * 60_000);
    const poser = async (nom: string, date?: Date) => {
      await writeFile(join(dossier(), nom), 'x');
      if (date) await utimes(join(dossier(), nom), date, date);
    };
    await poser(randomUUID(), vieux);
    await poser(`${t.fichiers[0].id}.part`, vieux);
    await poser('en-cours.part');
    await utimes(join(dossier(), t.fichiers[0].id), vieux, vieux);
    await service.purger();
    expect((await surDisque()).sort()).toEqual(
      [t.fichiers[0].id, 'en-cours.part'].sort(),
    );
  });

  it('un fichier qui résiste : l’envoi n’est pas dit effacé, la purge réessaie', async () => {
    const t = await envoyer([tom], [EPEE]);
    enBase(t).expireLe = new Date(0);
    const supprimer = jest
      .spyOn(
        service as unknown as { supprimer(): Promise<boolean> },
        'supprimer',
      )
      .mockResolvedValue(false);
    expect(await service.purger()).toBe(0);
    await retirer(t.id).expect(503);
    expect(enBase(t).etat).toBe('DISPONIBLE');
    supprimer.mockRestore();
    expect(await service.purger()).toBe(1);
  });
});
