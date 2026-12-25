import type { PrismaService } from '../prisma/prisma.service';
import type { WebhooksService } from '../webhooks/webhooks.service';
import { LoginAnomalyService, nomPays } from './login-anomaly.service';

// La recherche du pays envoie l'adresse d'une personne à un site extérieur :
// éteinte par défaut, et jamais pour une adresse privée.

let suivante = 1;
/** Une adresse publique d'exemple, neuve à chaque appel : le cache dure 24 h. */
const adresse = () => `203.0.113.${suivante++}`;

function monter(lastKnownCountry: string | null, countryCode = 'DE') {
  const prisma = {
    user: {
      findUnique: jest.fn().mockResolvedValue({
        id: 'u1',
        minecraftUsername: 'Ayame',
        lastKnownCountry,
      }),
      update: jest.fn().mockResolvedValue(undefined),
    },
    loginAnomaly: {
      create: jest.fn().mockResolvedValue(undefined),
      updateMany: jest.fn().mockResolvedValue(undefined),
    },
  };
  const webhooks = { securityAlert: jest.fn().mockResolvedValue(undefined) };
  const appel = jest
    .spyOn(global, 'fetch')
    .mockImplementation(() =>
      Promise.resolve(Response.json({ status: 'success', countryCode })),
    );
  const service = new LoginAnomalyService(
    prisma as unknown as PrismaService,
    webhooks as unknown as WebhooksService,
  );
  return { service, prisma, webhooks, appel };
}

describe('LoginAnomalyService — pays d’une connexion', () => {
  afterEach(() => {
    delete process.env.REBORN_GEO_IP;
    jest.restoreAllMocks();
  });

  it.each([undefined, '', '0', 'true'])(
    'REBORN_GEO_IP=%s : éteinte, rien ne sort',
    async (valeur) => {
      if (valeur !== undefined) process.env.REBORN_GEO_IP = valeur;
      const { service, prisma, appel } = monter('FR');
      await service.check('u1', adresse());
      expect(appel).not.toHaveBeenCalled();
      expect(prisma.loginAnomaly.create).not.toHaveBeenCalled();
    },
  );

  it.each([
    '127.0.0.1',
    '::1',
    '::ffff:127.0.0.1',
    '10.0.0.4',
    '::ffff:10.0.0.4',
    '172.18.0.5',
    '172.31.255.1',
    '192.168.1.20',
    '169.254.3.3',
    'fd00::12',
    'fe80::1',
  ])('allumée, l’adresse privée ou locale %s ne sort jamais', async (ip) => {
    process.env.REBORN_GEO_IP = '1';
    const { service, appel } = monter('FR');
    await service.check('u1', ip);
    expect(appel).not.toHaveBeenCalled();
  });

  it('nouveau pays : alerte en français, pays retenu', async () => {
    process.env.REBORN_GEO_IP = '1';
    const { service, prisma, webhooks } = monter('FR');
    const ip = adresse();
    await service.check('u1', ip, 'Navigateur');
    const reason = 'Nouveau pays : Allemagne (d’habitude : France)';
    expect(prisma.loginAnomaly.create).toHaveBeenCalledWith({
      data: {
        userId: 'u1',
        ipAddress: ip,
        country: 'DE',
        reason,
        notifiedVia: [],
      },
    });
    expect(webhooks.securityAlert).toHaveBeenCalledWith(
      expect.objectContaining({ reason, country: 'Allemagne' }),
    );
    expect(prisma.user.update).toHaveBeenCalledWith({
      where: { id: 'u1' },
      data: { lastKnownCountry: 'DE' },
    });
  });

  it.each([
    [null, 1],
    ['DE', 0],
  ])('pays connu : %s → aucune alerte', async (connu, ecritures) => {
    process.env.REBORN_GEO_IP = '1';
    const { service, prisma } = monter(connu);
    await service.check('u1', adresse());
    expect(prisma.loginAnomaly.create).not.toHaveBeenCalled();
    expect(prisma.user.update).toHaveBeenCalledTimes(ecritures);
  });

  it('nom du pays : code traduit, le reste tel quel', () => {
    expect(nomPays('BE')).toBe('Belgique');
    expect(nomPays('Belgique')).toBe('Belgique');
  });
});
