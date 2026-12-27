/* eslint-disable @typescript-eslint/no-unsafe-assignment, @typescript-eslint/no-unsafe-member-access, @typescript-eslint/no-unsafe-argument -- base Prisma simulée en mémoire, typée librement */
import {
  type ExecutionContext,
  type INestApplication,
  ServiceUnavailableException,
} from '@nestjs/common';
import { Test } from '@nestjs/testing';
import { Prisma, Role } from '@prisma/client';
import { randomUUID } from 'node:crypto';
import { mkdtempSync, readdirSync, rmSync } from 'node:fs';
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
import {
  generateStaffMediaId,
  signStaffMedia,
} from '../staff-messages/staff-media.config';
import { TransfertsService } from '../transferts/transferts.service';
import { adresseMiniature, LIMITES } from './avancees.config';
import {
  AvanceesController,
  MiniaturesPublicController,
} from './avancees.controller';
import {
  AvanceesService,
  type ListeAvancees,
  type Membre,
  type Realisation,
} from './avancees.service';

// Par HTTP et sur un vrai dossier ; la base est simulée en mémoire, et le
// retrait d'un envoi est éprouvé dans transferts.controller.spec.ts.

type Ligne = Record<string, any>;

/** Lit un `where` de Prisma (la partie utilisée ici). */
function vaut(v: any, attendu: any): boolean {
  if (attendu === undefined) return true;
  if (attendu === null || typeof attendu !== 'object') return v === attendu;
  if ('in' in attendu) return (attendu.in as unknown[]).includes(v);
  return Object.entries(attendu as Ligne).every(([k, x]) => vaut(v[k], x));
}

function creerBase(users: Ligne[]) {
  const db = {
    users,
    avancees: [] as Ligne[],
    realisations: [] as Ligne[],
    transferts: [] as Ligne[],
  };
  const jointe = (r: Ligne) => ({
    ...r,
    user: db.users.find((u) => u.id === r.userId),
    transfert: db.transferts.find((t) => t.id === r.transfertId) ?? null,
  });
  /** De la plus récente à la plus ancienne. */
  const realisations = (where: Ligne) =>
    db.realisations
      .map(jointe)
      .filter((r) => vaut(r, where))
      .reverse();
  const avancee = (userId: string) =>
    db.avancees.find((a) => a.userId === userId) ?? null;
  const prisma = {
    user: {
      findMany: ({ where, select }: Ligne) =>
        Promise.resolve(
          db.users
            .filter((u) => vaut(u, where))
            .map((u) => ({
              ...u,
              avancee: avancee(u.id as string),
              realisations: realisations({ userId: u.id }).slice(
                0,
                select.realisations.take as number,
              ),
            })),
        ),
    },
    avancee: {
      findUnique: ({ where }: Ligne) =>
        Promise.resolve(avancee(where.userId as string)),
      upsert: ({ where, create, update }: Ligne) => {
        const a = avancee(where.userId as string);
        if (a) Object.assign(a, update);
        else db.avancees.push({ depuis: new Date(), ...create });
        return Promise.resolve();
      },
    },
    transfert: {
      findFirst: ({ where }: Ligne) =>
        Promise.resolve(db.transferts.find((t) => vaut(t, where)) ?? null),
    },
    realisation: {
      findMany: ({ where, skip = 0 }: Ligne) =>
        Promise.resolve(realisations(where as Ligne).slice(skip as number)),
      findUnique: ({ where }: Ligne) =>
        Promise.resolve(realisations(where as Ligne)[0] ?? null),
      create: ({ data }: Ligne) => {
        // Contrainte d'unicité de `transfertId`.
        if (db.realisations.some((r) => r.transfertId === data.transfertId))
          return Promise.reject(
            new Prisma.PrismaClientKnownRequestError('unique', {
              code: 'P2002',
              clientVersion: 'x',
            }),
          );
        const r = { id: randomUUID(), createdAt: new Date(), ...data };
        db.realisations.push(r);
        return Promise.resolve(jointe(r));
      },
      deleteMany: ({ where }: Ligne) => {
        const avant = db.realisations.length;
        db.realisations = db.realisations.filter((r) => !vaut(r, where));
        return Promise.resolve({ count: avant - db.realisations.length });
      },
    },
  };
  return { db, prisma };
}

const WEBP = Buffer.from('RIFF\x10\0\0\0WEBPVP8 image', 'latin1');

describe('Avancées (HTTP, vrai dossier)', () => {
  const avant = { ...process.env };
  let app: INestApplication<App>;
  let racine: string;
  let base: ReturnType<typeof creerBase>;
  let user: RequestUser;
  const journal: LogInput[] = [];
  const retirerEnvoi = jest.fn();

  const compte = (pseudo: string, role: Role, plus: Ligne = {}): Ligne => ({
    id: randomUUID(),
    minecraftUsername: pseudo,
    minecraftUuid: randomUUID(),
    role,
    banned: false,
    ...plus,
  });
  let lea: Ligne;
  let tom: Ligne;
  let chef: Ligne;
  let gris: Ligne;

  /** Les requêtes suivantes partent de ce compte. */
  const je = (u: Ligne) => {
    user = { sub: u.id as string, uuid: 'x', role: u.role as Role };
  };
  const http = () => request(app.getHttpServer());
  const url = '/v1/admin/avancees';
  const lister = async () =>
    (await http().get(url).expect(200)).body as ListeAvancees;
  const ecrire = (corps: object) => http().patch(`${url}/moi`).send(corps);
  const toutes = async (u: Ligne) =>
    (await http().get(`${url}/membres/${u.id}/realisations`).expect(200))
      .body as Realisation[];
  const retirer = (id: string) => http().delete(`${url}/realisations/${id}`);
  const messageDe = async (envoi: request.Test) =>
    ((await envoi).body as { message: string }).message;
  const surDisque = () => readdirSync(join(racine, '.avancees'));

  /** Un envoi du dépôt temporaire, prêt à être joint par `u`. */
  function envoi(u: Ligne, plus: Ligne = {}): Ligne {
    const t = {
      id: randomUUID(),
      expediteurId: u.id,
      equipe: true,
      etat: 'DISPONIBLE',
      expireLe: new Date(Date.now() + 7 * 86_400_000),
      fichiers: [{ id: 'f1', nom: 'kirin.bbmodel', taille: 42 }],
      ...plus,
    };
    base.db.transferts.push(t);
    return t;
  }
  function joindre(t: Ligne, image?: Buffer, titre = 'Kirin') {
    const r = http()
      .post(`${url}/moi/realisations`)
      .field('titre', titre)
      .field('envoiId', t.id as string);
    return image ? r.attach('miniature', image, 'm.webp') : r;
  }
  const jointe = async (image?: Buffer) =>
    (await joindre(envoi({ id: user.sub }), image).expect(201))
      .body as Realisation;

  beforeEach(async () => {
    journal.length = 0;
    retirerEnvoi.mockReset().mockResolvedValue({ ok: true });
    lea = compte('Lea', Role.MODELISATEUR);
    tom = compte('Tom', Role.DEVELOPPEUR);
    chef = compte('Chef', Role.ADMIN);
    gris = compte('Gris', Role.TESTEUR);
    base = creerBase([
      lea,
      gris,
      tom,
      chef,
      compte('Joueur', Role.WHITELISTED),
      compte('Banni', Role.MODERATOR, { banned: true }),
    ]);
    racine = mkdtempSync(join(tmpdir(), 'reborn-avancees-'));
    process.env.REBORN_UPLOAD_DIR = racine;
    process.env.REBORN_PUBLIC_API_URL = 'https://api.test';
    process.env.REBORN_MEDIA_SIGNING_SECRET = 'secret-de-test';
    const moduleRef = await Test.createTestingModule({
      controllers: [AvanceesController, MiniaturesPublicController],
      providers: [
        AvanceesService,
        { provide: PrismaService, useValue: base.prisma },
        { provide: TransfertsService, useValue: { retirer: retirerEnvoi } },
        {
          provide: JournalServeurs,
          useValue: { noter: (e: LogInput) => journal.push(e) },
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
    app = moduleRef.createNestApplication<INestApplication<App>>();
    app.setGlobalPrefix('v1');
    app.useGlobalPipes(new RebornValidationPipe());
    await app.init();
    je(lea);
  });

  afterEach(async () => {
    await app.close();
    process.env = { ...avant };
    rmSync(racine, { recursive: true, force: true });
  });

  it('mon texte : chez moi seulement, daté quand il change, vide = rien en cours', async () => {
    expect((await lister()).moi).toEqual({
      id: lea.id,
      pseudo: 'Lea',
      uuid: lea.minecraftUuid,
      grade: 'MODELISATEUR',
      texte: '',
      depuis: null,
      realisations: [],
    });
    const ecrit = (await ecrire({ texte: ' Le Kirin ' }).expect(200))
      .body as Membre;
    expect(ecrit).toMatchObject({ id: lea.id, texte: 'Le Kirin' });

    const vieux = new Date(0);
    base.db.avancees[0].depuis = vieux;
    await ecrire({ texte: 'Le Kirin' }).expect(200);
    expect(base.db.avancees[0].depuis).toBe(vieux);
    await ecrire({ texte: 'Le Kirin, animations' }).expect(200);
    expect(+base.db.avancees[0].depuis).toBeGreaterThan(0);

    expect(await messageDe(ecrire({ texte: 'x'.repeat(201) }))).toBe(
      'Texte trop long : 200 caractères au plus.',
    );
    // L'identifiant ne se choisit pas.
    await ecrire({ texte: 'x', userId: tom.id }).expect(400);
    expect((await ecrire({ texte: '  ' })).body).toMatchObject({
      texte: '',
      depuis: null,
    });
    expect(base.db.avancees).toHaveLength(1);
  });

  it('l’équipe : sans moi, les textes récents d’abord, puis par rang et pseudo', async () => {
    base.db.avancees.push(
      { userId: gris.id, texte: 'Tests', depuis: new Date(1000) },
      { userId: tom.id, texte: 'Combat', depuis: new Date(2000) },
    );
    const noms = async () => (await lister()).equipe.map((m) => m.pseudo);
    expect(await noms()).toEqual(['Tom', 'Gris', 'Chef']);
    // Rétrogradé : il disparaît, ses données restent.
    tom.role = Role.PLAYER;
    expect(await noms()).toEqual(['Gris', 'Chef']);
    expect(base.db.avancees).toHaveLength(2);
    expect((await lister()).limites).toEqual(LIMITES);
  });

  it('réalisation : fichiers tant que l’envoi est là, puis la miniature seule', async () => {
    const t = envoi(lea);
    const r = (await joindre(t, WEBP, ' Kirin ').expect(201))
      .body as Realisation;
    expect(r).toMatchObject({
      titre: 'Kirin',
      fichiers: t.fichiers,
      envoiId: t.id,
      expireLe: (t.expireLe as Date).toISOString(),
    });
    t.etat = 'EFFACE';
    je(tom);
    const [vue] = (await lister()).equipe.find(
      (m) => m.pseudo === 'Lea',
    )!.realisations;
    expect(vue).toEqual({ ...r, fichiers: [], envoiId: null, expireLe: null });
    expect(await toutes(lea)).toEqual([vue]);

    const { pathname, search } = new URL(r.miniature!);
    const image = await http().get(pathname + search);
    expect(image.status).toBe(200);
    expect(WEBP.equals(image.body as Buffer)).toBe(true);
    expect(image.headers).toMatchObject({
      'content-type': 'image/webp',
      'cache-control': 'private, max-age=3600',
      'x-content-type-options': 'nosniff',
    });
    lea.banned = true;
    expect(await toutes(lea)).toEqual([]);
  });

  it('miniature : 404 sans bonne signature, périmée, absente ou hors du dossier', async () => {
    const { pathname, searchParams } = new URL((await jointe(WEBP)).miniature!);
    const exp = Number(searchParams.get('exp'));
    const nom = pathname.split('/').pop()!;
    const lire = (id: string, e: number, sig = signStaffMedia(id, e)) =>
      http().get(`${url}/miniatures/${id}?exp=${e}&sig=${sig}`);
    await lire(nom, exp).expect(200);
    await lire(nom, exp, 'a'.repeat(64)).expect(404);
    await lire(nom, exp + 1, searchParams.get('sig')!).expect(404);
    await lire(nom, Math.floor(Date.now() / 1000) - 1).expect(404);
    await lire(generateStaffMediaId('image/webp'), exp).expect(404);
    await lire('..%2F..%2Fsecret.webp', exp).expect(404);
    await http().get(pathname).expect(404);
  });

  it('adresse d’une miniature : la même pendant une heure, valable une heure au moins', () => {
    const adresse = (t: string) => adresseMiniature('a.webp', Date.parse(t));
    const debut = adresse('2026-12-28T10:00:00Z');
    expect(adresse('2026-12-28T10:59:59Z')).toBe(debut);
    expect(adresse('2026-12-28T11:00:00Z')).not.toBe(debut);
    expect(new URL(debut).searchParams.get('exp')).toBe(
      String(Date.parse('2026-12-28T12:00:00Z') / 1000),
    );
  });

  it('refus : envoi d’un autre, nominatif, pas parti, effacé ou déjà joint', async () => {
    for (const t of [
      envoi(tom),
      envoi(lea, { equipe: false }),
      envoi(lea, { etat: 'PREPARATION' }),
      envoi(lea, { etat: 'EFFACE' }),
    ])
      expect(await messageDe(joindre(t, WEBP).expect(404))).toBe(
        'Ces fichiers ne sont plus disponibles.',
      );
    const t = envoi(lea);
    await joindre(t, WEBP).expect(201);
    expect(await messageDe(joindre(t, WEBP).expect(409))).toBe(
      'Ces fichiers sont déjà joints à une réalisation.',
    );
    expect(base.db.realisations).toHaveLength(1);
    expect(surDisque()).toHaveLength(1);
  });

  it('refus : titre vide ou trop long, miniature trop lourde ou qui n’en est pas une', async () => {
    const t = envoi(lea);
    expect(await messageDe(joindre(t, WEBP, '  ').expect(400))).toBe(
      'Donne un titre à ta réalisation.',
    );
    expect(await messageDe(joindre(t, WEBP, 'x'.repeat(121)))).toBe(
      'Titre trop long : 120 caractères au plus.',
    );
    expect(await messageDe(joindre(t, Buffer.from('<svg/>')).expect(400))).toBe(
      'La miniature n’est pas une image.',
    );
    const lourde = Buffer.concat([WEBP, Buffer.alloc(LIMITES.miniatureMax)]);
    expect(await messageDe(joindre(t, lourde).expect(413))).toBe(
      'Miniature trop lourde : 200 Ko au plus.',
    );
    expect(base.db.realisations).toEqual([]);
    expect(surDisque()).toEqual([]);
  });

  it('30 par membre : la plus ancienne part, avec sa miniature', async () => {
    const premiere = await jointe(WEBP);
    for (let i = 1; i < LIMITES.parMembre; i++) await jointe();
    expect(surDisque()).toHaveLength(1);
    const derniere = await jointe();
    const ids = (await toutes(lea)).map((r) => r.id);
    expect(ids).toHaveLength(LIMITES.parMembre);
    expect(ids[0]).toBe(derniere.id);
    expect(ids).not.toContain(premiere.id);
    expect(surDisque()).toEqual([]);
    expect((await lister()).moi.realisations.map((r) => r.id)).toEqual(
      ids.slice(0, 5),
    );
  });

  it('la liste en donne une de plus que les 4 de la carte, s’il y en a : « Tout voir »', async () => {
    const vues = async () => {
      je(tom);
      const { equipe } = await lister();
      je(lea);
      return equipe.find((m) => m.pseudo === 'Lea')!.realisations.length;
    };
    for (const attendu of [1, 2, 3, 4, 5, 5]) {
      await jointe();
      expect(await vues()).toBe(attendu);
    }
  });

  it('retirer la mienne : son envoi et sa miniature partent, rien au journal', async () => {
    const r = await jointe(WEBP);
    // Réponse perdue, puis « Annuler » : le panel la retrouve par son envoi.
    expect((await lister()).moi.realisations).toMatchObject([
      { id: r.id, envoiId: r.envoiId },
    ]);
    // L'envoi résiste : la réalisation reste.
    retirerEnvoi.mockRejectedValueOnce(new ServiceUnavailableException());
    await retirer(r.id).expect(503);
    expect(base.db.realisations).toHaveLength(1);

    await retirer(r.id).expect(200, { ok: true });
    expect(retirerEnvoi).toHaveBeenLastCalledWith(user, r.envoiId);
    expect(base.db.realisations).toEqual([]);
    expect(surDisque()).toEqual([]);
    expect(journal).toEqual([]);
    await retirer(r.id).expect(404);
  });

  it('celle d’un autre : la Direction seulement, au journal', async () => {
    const r = await jointe(WEBP);
    je(tom);
    expect(await messageDe(retirer(r.id).expect(403))).toBe(
      'Tu ne peux retirer que tes propres réalisations.',
    );
    expect(retirerEnvoi).not.toHaveBeenCalled();
    je(chef);
    await retirer(r.id).expect(200);
    expect(base.db.realisations).toEqual([]);
    expect(journal).toEqual([
      {
        actorId: chef.id,
        action: 'avancees.retrait',
        targetUserId: lea.id,
        targetEntity: `realisation:${r.id}`,
        metadata: { titre: 'Kirin' },
        source: 'panel',
      },
    ]);
  });

  it('un joueur est refusé partout', async () => {
    je(base.db.users.find((u) => u.minecraftUsername === 'Joueur')!);
    await http().get(url).expect(403);
    await ecrire({ texte: 'x' }).expect(403);
    await joindre(envoi(lea)).expect(403);
  });
});
