import {
  type ExecutionContext,
  type INestApplication,
  Logger,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { Test } from '@nestjs/testing';
import { Role } from '@prisma/client';
import { json } from 'express';
import {
  type OutgoingHttpHeaders,
  request as requeteHttp,
  type Server,
} from 'node:http';
import type { AddressInfo } from 'node:net';
import request from 'supertest';
import type { App } from 'supertest/types';
import { AuditService, type LogInput } from '../audit/audit.service';
import type { RequestUser } from '../auth/current-user.decorator';
import { JwtAuthGuard } from '../auth/jwt-auth.guard';
import { RebornValidationPipe } from '../common/pipes/validation.pipe';
import { PrismaService } from '../prisma/prisma.service';
import { YAML_TAILLE_MAX } from './files.commandes';
import { FilesController } from './files.controller';
import { FilesDoubleAuthGuard } from './files-double-auth.guard';
import { LIMITES } from './files.envoi';
import { FilesService } from './files.service';

// Bout à bout par HTTP, derrière le même lecteur JSON de 1 Mo que main.ts : un
// fichier passe en corps brut, et rien n'en est lu tant qu'il n'est pas permis.
// Le SFTP est un faux disque.

const MO = 1024 * 1024;
const PACK = 'plugins/Nexo/pack/kirin.bbmodel';
const OBJET = 'plugins/Nexo/items/k.yml';

describe('fichiers — envoi en corps brut', () => {
  let app: INestApplication<App>;
  let user: RequestUser;
  const disque = new Map<string, Buffer>();
  /** Fichiers en cours d'écriture, et combien ont été écrits à deux. */
  const ouverts = new Set<string>();
  let ensemble = 0;
  const journal: LogInput[] = [];

  const je = (role: Role, mfa = true) => {
    user = { sub: 'u1', uuid: 'x', role, mfa };
  };
  const envoyer = (chemin: string, octets: Buffer, route = 'upload?path=') =>
    request(app.getHttpServer())
      .post(`/v1/files/${route}${encodeURIComponent(chemin)}`)
      .set('Content-Type', 'application/octet-stream')
      .send(octets);
  const ecrire = (chemin: string, content: string) =>
    request(app.getHttpServer())
      .post('/v1/files/write')
      .send({ path: chemin, content });
  const serveur = () => app.getHttpServer() as unknown as Server;
  const messageDe = async (envoi: request.Test) =>
    ((await envoi).body as { message: string }).message;

  /** Envoie les en-têtes et le début du corps, puis attend : la réponse, ou une coupure. */
  const commencer = (
    chemin: string,
    headers: OutgoingHttpHeaders,
    route = 'upload?path=',
  ) =>
    new Promise<{ statut: number; message: string } | null>((oui) => {
      const { port } = serveur().address() as AddressInfo;
      const requete = requeteHttp(
        {
          port,
          method: 'POST',
          path: `/v1/files/${route}${encodeURIComponent(chemin)}`,
          headers: { 'Content-Type': 'application/octet-stream', ...headers },
        },
        (res) => {
          let texte = '';
          res.on('data', (t: Buffer) => (texte += t.toString()));
          res.on('end', () => {
            const { message } = JSON.parse(texte) as { message: string };
            oui({ statut: res.statusCode!, message });
            requete.destroy();
          });
        },
      );
      requete.on('error', () => oui(null));
      requete.write(Buffer.alloc(1000));
      setTimeout(() => (requete.destroy(), oui(null)), 1_000).unref();
    });

  beforeEach(async () => {
    for (const niveau of ['log', 'warn', 'error'] as const)
      jest.spyOn(Logger.prototype, niveau).mockImplementation(() => undefined);
    disque.clear();
    ensemble = 0;
    journal.length = 0;
    const moduleRef = await Test.createTestingModule({
      controllers: [FilesController],
      providers: [
        FilesService,
        FilesDoubleAuthGuard,
        { provide: ConfigService, useValue: { get: () => undefined } },
        {
          provide: AuditService,
          useValue: { log: (e: LogInput) => journal.push(e) },
        },
        {
          provide: PrismaService,
          useValue: {
            user: {
              findUnique: () => Promise.resolve({ twoFactorEnabled: true }),
            },
            serverCommand: { create: () => Promise.resolve({ id: 'c1' }) },
          },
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
    app.use(json({ limit: '1mb' }));
    app.setGlobalPrefix('v1');
    app.useGlobalPipes(new RebornValidationPipe());
    await app.listen(0);
    const sftp = {
      exists: (p: string) => Promise.resolve(disque.has(p) ? '-' : false),
      get: (p: string) => Promise.resolve(disque.get(p)),
      // Comme le vrai : le fichier est vidé, puis rempli morceau par morceau.
      put: async (b: Buffer, p: string) => {
        if (ouverts.has(p)) ensemble++;
        ouverts.add(p);
        disque.set(p, Buffer.alloc(0));
        for (let i = 0; i < b.length; i += MO) {
          await new Promise((r) => setTimeout(r, 20));
          disque.set(p, b.subarray(0, i + MO));
        }
        ouverts.delete(p);
      },
      delete: (p: string) => Promise.resolve(disque.delete(p)),
      mkdir: () => Promise.resolve(),
    };
    app.get<{ withSftp: unknown }>(FilesService).withSftp = (
      fn: (s: typeof sftp) => unknown,
    ) => fn(sftp);
    je(Role.DEVELOPPEUR);
  });

  afterEach(async () => {
    serveur().closeAllConnections();
    await app.close();
    jest.restoreAllMocks();
  });

  it('un fichier de 5 Mo arrive à l’octet près, et au journal', async () => {
    const octets = Buffer.alloc(5 * MO, 'é\0{"');
    expect((await envoyer(PACK, octets).expect(201)).body).toEqual({
      path: PACK,
      size: octets.length,
    });
    expect(disque.get(PACK)?.equals(octets)).toBe(true);
    expect(journal).toMatchObject([
      { action: 'files.upload', targetEntity: `file:${PACK}` },
    ]);
    // Au plus juste, et vide.
    await envoyer(PACK, Buffer.alloc(LIMITES.fichier)).expect(201);
    await envoyer('plugins/Nexo/pack/vide.txt', Buffer.alloc(0)).expect(201);
    expect(disque.get('plugins/Nexo/pack/vide.txt')).toHaveLength(0);
  });

  it('deux envois ensemble sur le même fichier se suivent, sans se mélanger', async () => {
    const envois = ['a', 'b', 'c'].map((c) => Buffer.alloc(4 * MO, c));
    await Promise.all(envois.map((o) => envoyer(PACK, o).expect(201)));
    expect(ensemble).toBe(0);
    expect(envois.some((o) => disque.get(PACK)?.equals(o))).toBe(true);
    // Un envoi qui échoue laisse la place au suivant.
    const service = app.get<{ withSftp: unknown }>(FilesService);
    const marche = service.withSftp;
    service.withSftp = () => {
      service.withSftp = marche;
      return Promise.reject(new Error('coupé'));
    };
    const statuts = await Promise.all(
      envois.map(async (o) => (await envoyer(PACK, o)).status),
    );
    expect(statuts.sort()).toEqual([201, 201, 500]);
  });

  it('deux enregistrements ensemble gardent les secrets du fichier', async () => {
    const chemin = 'plugins/ShinobiCore/config.yml';
    const secret = 'secret-d-essai-jamais-reel-0123456789';
    const config = `reborn:\n  mode: dev\n  game-secret: "${secret}"\n`;
    disque.set(chemin, Buffer.from(config));
    je(Role.ADMIN);
    const masque = config.replace(`"${secret}"`, '"(masqué)"');
    await Promise.all(
      ['a', 'b', 'c'].map((mode) =>
        ecrire(chemin, masque.replace('dev', mode)).expect(201),
      ),
    );
    expect(disque.get(chemin)?.toString()).toContain(secret);
    // Vidé par une écriture coupée : « (masqué) » ne prend pas la place du secret.
    disque.set(chemin, Buffer.alloc(0));
    expect(await messageDe(ecrire(chemin, masque).expect(403))).toContain(
      'seul le propriétaire',
    );
    disque.delete(chemin);
    await ecrire(chemin, masque).expect(403);
    expect(disque.has(chemin)).toBe(false);
  });

  it('au-dessus de 8 Mo : refusé, avec une phrase claire', async () => {
    const trop = { 'Content-Length': LIMITES.fichier + 1 };
    expect(await commencer(PACK, trop)).toEqual({
      statut: 413,
      message: '« kirin.bbmodel » dépasse 8 Mo, le maximum par fichier.',
    });
    expect(
      await commencer('kunai', trop, 'nexo/animated-item?id='),
    ).toMatchObject({
      statut: 413,
      message: '« kunai.png » dépasse 8 Mo, le maximum par fichier.',
    });
    expect(disque.size + journal.length).toBe(0);
  });

  it('tout est contrôlé avant de lire le corps', async () => {
    const permis = { 'Content-Length': 5 * MO };
    je(Role.DEVELOPPEUR, false);
    expect(await commencer(PACK, permis)).toMatchObject({
      statut: 403,
      message: expect.stringContaining('avec ton code') as string,
    });
    je(Role.MODERATOR);
    expect(await commencer(PACK, permis)).toMatchObject({ statut: 403 });
    je(Role.BUILDER);
    expect(await commencer(PACK, permis)).toMatchObject({ statut: 403 });
    je(Role.GRAPHISTE);
    expect(await commencer(OBJET, permis)).toMatchObject({
      statut: 403,
      message: 'Ton grade lit ce dossier sans pouvoir y écrire.',
    });
    // Permis, mais jamais arrivé en entier : rien n'est posé sur le serveur.
    je(Role.DEVELOPPEUR);
    expect(await commencer(PACK, permis)).toBeNull();
    expect(disque.size + journal.length).toBe(0);
  });

  it('sans taille annoncée, l’envoi s’arrête à la limite', async () => {
    const { port } = serveur().address() as AddressInfo;
    const morceau = Buffer.alloc(MO);
    async function* sansFin() {
      for (let i = 0; i < 50; i++) {
        await new Promise((r) => setTimeout(r, 1));
        yield morceau;
      }
    }
    const reponse = await fetch(
      `http://127.0.0.1:${port}/v1/files/upload?path=${PACK}`,
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/octet-stream' },
        body: sansFin() as unknown as BodyInit,
        duplex: 'half',
      } as RequestInit,
    ).catch(() => null);
    expect([undefined, 413]).toContain(reponse?.status);
    expect(disque.size).toBe(0);
  });

  it('le JSON d’avant n’est plus lu : l’envoi doit être en corps brut', async () => {
    await request(app.getHttpServer())
      .post(`/v1/files/upload?path=${PACK}`)
      .send({ path: PACK, contentBase64: 'YQ==' })
      .expect(415);
    expect(disque.size).toBe(0);
  });

  it('un .yml surveillé reste contrôlé, 1 Mo au plus sous l’administrateur', async () => {
    const piege = Buffer.from('k:\n  commands:\n    console: [op Eve]\n');
    expect(await messageDe(envoyer(OBJET, piege).expect(403))).toContain(
      'lance une commande sur le serveur',
    );
    const gros = Buffer.alloc(YAML_TAILLE_MAX + 1, '# note\n');
    expect(await messageDe(envoyer(OBJET, gros).expect(400))).toBe(
      '« k.yml » est trop gros pour être contrôlé : 1 Mo au plus. Au-delà, demande à un administrateur.',
    );
    expect(disque.size).toBe(0);
    je(Role.ADMIN);
    await envoyer(OBJET, gros).expect(201);
    // Réglages aux secrets masqués : l'administrateur a la même limite.
    await envoyer('plugins/ShinobiCore/config.yml', gros).expect(400);
  });

  it('l’éditeur enregistre tout ce qu’il sait ouvrir, et pas plus', async () => {
    const chemin = 'plugins/Nexo/pack/lang.json';
    // Le pire cas courant : chaque caractère double dans le corps JSON.
    await ecrire(chemin, '"\n'.repeat(LIMITES.texte / 2)).expect(201);
    expect(disque.get(chemin)).toHaveLength(LIMITES.texte);
    // La limite est en octets : « é » en prend deux.
    expect(
      await messageDe(
        ecrire(chemin, 'é'.repeat(LIMITES.texte / 2 + 1)).expect(413),
      ),
    ).toBe(
      'Ce texte dépasse 400 Ko, le maximum dans l’éditeur. Envoie-le comme un fichier.',
    );
    expect(disque.get(chemin)).toHaveLength(LIMITES.texte);
    expect(LIMITES.texte).toBeLessThan(YAML_TAILLE_MAX);
    expect(YAML_TAILLE_MAX).toBeLessThan(LIMITES.fichier);
    const scopes = await request(app.getHttpServer()).get('/v1/files/scopes');
    expect(scopes.body).toMatchObject({
      fichierMax: LIMITES.fichier,
      raison: null,
    });
  });

  it('objet Nexo animé : la planche en corps brut, les réglages dans l’adresse', async () => {
    const planche = Buffer.alloc(2 * MO);
    Buffer.from('\x89PNG\r\n\x1a\n', 'latin1').copy(planche);
    planche.writeUInt32BE(16, 16);
    planche.writeUInt32BE(64, 20);
    const creer = (reglages: string) =>
      envoyer('kunai', planche, `nexo/animated-item?${reglages}&id=`);
    expect((await creer('name=Kunai&frametime=3').expect(201)).body).toEqual({
      itemId: 'nexo:kunai',
      animated: true,
      frames: 4,
      frametime: 3,
      files: expect.any(Array) as string[],
      reloadQueued: true,
    });
    const dossier = 'plugins/Nexo/pack/assets/reborn';
    expect(
      disque.get(`${dossier}/textures/item/kunai.png`)?.equals(planche),
    ).toBe(true);
    expect(disque.get('plugins/Nexo/items/kunai.yml')?.toString()).toContain(
      'itemname: "Kunai"',
    );
    expect((await creer('animated=false').expect(201)).body).toMatchObject({
      animated: false,
    });
    const court = planche.subarray(0, 100);
    for (const faux of ['frames=0', 'frames=abc', 'animated=peut-etre'])
      await envoyer('kunai', court, `nexo/animated-item?${faux}&id=`).expect(
        400,
      );
  });
});
