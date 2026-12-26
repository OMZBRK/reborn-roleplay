import type { INestApplication } from '@nestjs/common';
import { Test } from '@nestjs/testing';
import { mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import type { AddressInfo, Server } from 'node:net';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { generateStaffMediaId, signStaffMedia } from './staff-media.config';
import { StaffMediaService } from './staff-media.service';
import { StaffMediaPublicController } from './staff-messages.controller';

/** L'aperçu du panel lit l'image par son URL signée, dans un dossier dont le nom commence par un point. */
describe('lecture d’une image du panel', () => {
  const PNG = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 1]);
  const avant = { ...process.env };
  let dossier: string;
  let app: INestApplication;
  let base: string;

  beforeAll(async () => {
    dossier = mkdtempSync(join(tmpdir(), 'reborn-media-'));
    process.env.REBORN_UPLOAD_DIR = dossier;
    delete process.env.REBORN_STAFF_MEDIA_DIR;
    process.env.REBORN_MEDIA_SIGNING_SECRET = 'secret-de-test';
    const module = await Test.createTestingModule({
      controllers: [StaffMediaPublicController],
      providers: [StaffMediaService],
    }).compile();
    app = module.createNestApplication();
    const serveur = (await app.listen(0, '127.0.0.1')) as Server;
    const { port } = serveur.address() as AddressInfo;
    base = `http://127.0.0.1:${port}/admin/discord/media`;
  });

  afterAll(async () => {
    await app.close();
    process.env = avant;
    rmSync(dossier, { recursive: true, force: true });
  });

  const adresse = (id: string, exp: number, sig = signStaffMedia(id, exp)) =>
    `${base}/${id}?exp=${exp}&sig=${sig}`;

  it('rend l’image, et 404 sans bonne signature ou sans fichier', async () => {
    const exp = Math.floor(Date.now() / 1000) + 60;
    const id = generateStaffMediaId('image/png');
    writeFileSync(join(dossier, '.staff-media', id), PNG);

    const bonne = await fetch(adresse(id, exp));
    expect(bonne.status).toBe(200);
    expect(bonne.headers.get('content-type')).toBe('image/png');
    expect(Buffer.from(await bonne.arrayBuffer()).equals(PNG)).toBe(true);

    expect((await fetch(adresse(id, exp, 'a'.repeat(64)))).status).toBe(404);
    const absent = generateStaffMediaId('image/png');
    expect((await fetch(adresse(absent, exp))).status).toBe(404);
  });
});
