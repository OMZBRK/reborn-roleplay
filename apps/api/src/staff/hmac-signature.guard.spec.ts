import type { ExecutionContext } from '@nestjs/common';
import { GUARDS_METADATA } from '@nestjs/common/constants';
import { Prisma } from '@prisma/client';
import { createHmac, randomUUID } from 'node:crypto';
import type { PrismaService } from '../prisma/prisma.service';
import { HmacSignatureGuard } from './hmac-signature.guard';
import { StaffController } from './staff.controller';

// Signature des requêtes du bot (contrat REBORN-GAME-V1) : une requête captée ne
// se rejoue ni plus tard, ni ailleurs, ni avec un autre corps.

const SECRET = 'secret-d-essai-jamais-reel-0123456789';
const CORPS = JSON.stringify({ minecraftUsername: 'Eve', role: 'ADMIN' });
const ROUTE = '/v1/staff/role';

function signer(o: Partial<Record<string, string>> = {}) {
  const methode = o.methode ?? 'POST';
  const serveur = o.serveur ?? 'bot';
  const date = o.date ?? String(Math.floor(Date.now() / 1000));
  const nonce = o.nonce ?? randomUUID();
  // Écrit à la main, comme api-client.ts du bot : le contrat, pas le code de l'API.
  const chaine = `REBORN-GAME-V1\n${methode}\n${o.chemin ?? ROUTE}\n${serveur}\n${date}\n${nonce}\n${o.corps ?? CORPS}`;
  return {
    'x-reborn-server': serveur,
    'x-reborn-timestamp': date,
    'x-reborn-nonce': nonce,
    'x-reborn-signature': createHmac('sha256', o.secret ?? SECRET)
      .update(chaine)
      .digest('hex'),
  };
}
const ancienne = (corps: string) => ({
  'x-reborn-signature': createHmac('sha256', SECRET)
    .update(corps)
    .digest('hex'),
});

describe('HmacSignatureGuard — requêtes du bot', () => {
  const avant = process.env.REBORN_WEBHOOK_SECRET;
  let garde: HmacSignatureGuard;
  let nonces: Set<string>;

  beforeEach(() => {
    process.env.REBORN_WEBHOOK_SECRET = SECRET;
    nonces = new Set();
    const create = ({ data }: { data: { nonce: string } }) => {
      if (nonces.has(data.nonce)) {
        return Promise.reject(
          new Prisma.PrismaClientKnownRequestError('double', {
            code: 'P2002',
            clientVersion: 'essai',
          }),
        );
      }
      nonces.add(data.nonce);
      return Promise.resolve(data);
    };
    garde = new HmacSignatureGuard({
      gameRequestNonce: { create },
    } as unknown as PrismaService);
    jest.spyOn(garde['logger'], 'warn').mockImplementation();
  });
  afterAll(() => {
    if (avant === undefined) delete process.env.REBORN_WEBHOOK_SECRET;
    else process.env.REBORN_WEBHOOK_SECRET = avant;
  });

  const passer = (
    headers: Record<string, string>,
    o: {
      method?: string;
      originalUrl?: string;
      corps?: string;
      route?: keyof StaffController;
    } = {},
  ) =>
    garde.canActivate({
      switchToHttp: () => ({
        getRequest: () => ({
          method: o.method ?? 'POST',
          originalUrl: o.originalUrl ?? ROUTE,
          headers,
          rawBody: Buffer.from(o.corps ?? CORPS),
        }),
      }),
      getHandler: () => StaffController.prototype[o.route ?? 'setPlayerRole'],
    } as unknown as ExecutionContext);

  it('tout le contrôleur est derrière elle', () => {
    expect(Reflect.getMetadata(GUARDS_METADATA, StaffController)).toEqual([
      HmacSignatureGuard,
    ]);
  });

  it('une requête bien signée passe une seule fois', async () => {
    const h = signer();
    await expect(passer(h)).resolves.toBe(true);
    await expect(passer(h)).rejects.toMatchObject({ status: 401 });
  });

  it('refusée sur une autre route, une autre méthode, un autre corps, ou trop tard', async () => {
    const vieux = String(Math.floor(Date.now() / 1000) - 61);
    const refusees: Array<[Record<string, string>, object?]> = [
      [signer(), { originalUrl: '/v1/staff/tickets/1' }],
      [signer(), { originalUrl: `${ROUTE}?x=1` }],
      [signer(), { method: 'PATCH' }],
      [signer(), { corps: CORPS.replace('Eve', 'Bob') }],
      [signer({ date: vieux })],
      [signer({ secret: `${SECRET}x` })],
      [signer({ serveur: 'dev' })],
      [{ ...signer(), 'x-reborn-nonce': randomUUID() }],
      [{}],
    ];
    for (const [h, o] of refusees) {
      await expect(passer(h, o)).rejects.toMatchObject({ status: 401 });
    }
    expect(nonces.size).toBe(0);
  });

  it('l’ancienne signature (corps seul) ne vaut plus nulle part', async () => {
    const admises: string[] = [];
    for (const route of Object.getOwnPropertyNames(StaffController.prototype)) {
      if (route === 'constructor') continue;
      await passer(ancienne(CORPS), {
        route: route as keyof StaffController,
      }).then(
        () => admises.push(route),
        () => undefined,
      );
    }
    expect(admises).toEqual([]);
  });

  it('sans secret côté API : tout est refusé', async () => {
    delete process.env.REBORN_WEBHOOK_SECRET;
    await expect(passer(signer())).rejects.toMatchObject({ status: 401 });
  });
});
