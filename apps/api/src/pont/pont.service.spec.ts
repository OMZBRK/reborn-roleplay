import { type HttpException, Logger } from '@nestjs/common';
import type { LogInput } from '../audit/audit.service';
import {
  DELAI_RETOUR_MS,
  EN_LIGNE_MS,
  EXPIRATION_MS,
  REGARD_MS,
} from './pont.delais';
import { octets } from './pont.echange';
import { JournalServeurs } from './pont.journal';
import {
  ECHANGES_SANS_PONT,
  ORDRES_MAX,
  ORDRES_OCTETS_MAX,
  ORDRES_PAR_MINUTE,
  PontService,
  URGENCES_PAR_MINUTE,
  type ModulePont,
} from './pont.service';

const DEBUT = new Date('2026-12-26T12:00:00Z').getTime();
const METEO: ModulePont = {
  nom: 'meteo',
  titre: 'Météo',
  actions: ['pluie', 'soleil'],
};

describe('PontService', () => {
  let service: PontService;
  let journal: (LogInput & { createdAt: Date })[];
  let file: JournalServeurs;
  let prisma: { auditLog: { findMany: jest.Mock } };
  /** Ce qui se passe pendant l'écriture de l'envoi au journal. */
  let ecrire: () => void;

  const creer = () =>
    new PontService(prisma as never, file, {
      serveursConnus: ['dev', 'build'],
    } as never);

  beforeEach(() => {
    jest.useFakeTimers({ now: DEBUT, doNotFake: ['nextTick'] });
    jest.spyOn(Logger.prototype, 'warn').mockImplementation(() => undefined);
    jest.spyOn(Logger.prototype, 'error').mockImplementation(() => undefined);
    journal = [];
    ecrire = () => undefined;
    const log = async (e: LogInput) => {
      await Promise.resolve();
      journal.push({ ...e, createdAt: new Date() });
    };
    file = new JournalServeurs({
      log,
      logStrict: async (e: LogInput) => {
        ecrire();
        await log(e);
      },
    } as never);
    prisma = {
      auditLog: {
        findMany: jest.fn(
          ({
            where,
          }: {
            where: { action: string | { in: string[] }; targetEntity: string };
          }) => {
            const actions =
              typeof where.action === 'string'
                ? [where.action]
                : where.action.in;
            return Promise.resolve(
              journal
                .filter(
                  (e) =>
                    actions.includes(e.action) &&
                    e.targetEntity === where.targetEntity,
                )
                .reverse()
                .map((e) => ({
                  ...e,
                  actor: { minecraftUsername: e.actorId.replace('u-', '') },
                })),
            );
          },
        ),
      },
    };
    service = creer();
  });

  afterEach(() => {
    jest.useRealTimers();
    jest.restoreAllMocks();
  });

  const avancer = (ms: number) => jest.setSystemTime(Date.now() + ms);

  const module = (o: object = {}) => ({
    module: 'meteo',
    version: '1.0.0',
    empreinte: 'e1',
    ...o,
  });
  const pont = (modules: object[] = [module()], resultats: object[] = []) => ({
    version: 1,
    modules,
    resultats,
  });
  const echanger = (brut: unknown = pont(), session = 's1', serveur = 'dev') =>
    service.echanger(serveur, session, brut);
  const envoyer = (o: object = {}, serveur = 'dev') =>
    service.envoyer(serveur, METEO, {
      action: 'pluie',
      donnees: { force: 2 },
      resume: 'Faire pleuvoir',
      acteurId: 'u-Lea',
      acteur: 'Lea',
      metadata: { force: 2 },
      ...o,
    });
  const issues = async () => {
    await file.aJour();
    return journal
      .filter((e) => e.action === 'meteo.issue')
      .map((e) => (e.metadata as { issue: string }).issue);
  };
  async function code(p: Promise<unknown>) {
    const e = await p.then(
      () => null,
      (err: HttpException) => err,
    );
    const corps = e?.getResponse() as { code: string; message: string };
    return `${e?.getStatus()} ${corps?.code}`;
  }

  // ─────────── Regard, état, détail ───────────

  it('sans regard ni ordre : rien n’est demandé', () => {
    expect(echanger()).toEqual({
      pont: { version: 1, suivis: [], ordres: [] },
      presse: false,
    });
  });

  it('regarder un module le fait suivre pendant 10 s, avec l’empreinte déjà reçue', () => {
    service.regarder('dev', METEO);
    expect(echanger()).toMatchObject({
      pont: { suivis: [{ module: 'meteo', empreinte: null }] },
      presse: true,
    });
    const recu = echanger(
      pont([module({ etat: { ciel: 'gris' }, detail: { villes: 3 } })]),
    );
    expect(recu.pont.suivis).toEqual([{ module: 'meteo', empreinte: 'e1' }]);
    expect(service.vue('dev', METEO)).toEqual({
      enLigne: true,
      derniereNouvelle: DEBUT,
      installation: 'oui',
      versionPlugin: '1.0.0',
      retardMs: 0,
      etatA: DEBUT,
      etat: { ciel: 'gris' },
      empreinte: 'e1',
      detail: { villes: 3 },
    });
    avancer(REGARD_MS);
    expect(echanger()).toMatchObject({ pont: { suivis: [] }, presse: false });
  });

  it('état et détail non joints : les derniers restent, datés de leur arrivée', () => {
    echanger(pont([module({ etat: { ciel: 'gris' }, detail: { villes: 3 } })]));
    avancer(5000);
    // Le détail a changé là-bas, mais n'est pas encore arrivé ici.
    echanger(pont([module({ empreinte: 'e2' })]));
    expect(service.vue('dev', METEO)).toMatchObject({
      derniereNouvelle: DEBUT + 5000,
      etatA: DEBUT,
      etat: { ciel: 'gris' },
      empreinte: 'e1',
      detail: { villes: 3 },
    });
  });

  it('jeu figé : l’état est daté de son relevé, pas de son arrivée', () => {
    const module_ = module({ etat: { ciel: 'gris' } });
    echanger({ ...pont([module_]), ageMs: 400 });
    expect(service.vue('dev', METEO)).toMatchObject({
      retardMs: 400,
      etatA: DEBUT - 400,
    });
    // Le fil d'échange continue seul : même relevé, une minute plus tard.
    avancer(60_000);
    echanger({ ...pont([module_]), ageMs: 60_400 });
    expect(service.vue('dev', METEO)).toMatchObject({
      enLigne: true,
      derniereNouvelle: DEBUT + 60_000,
      retardMs: 60_400,
      etatA: DEBUT - 400,
    });
    // Reparti : le retard se voit même sans état joint (personne ne regardait).
    echanger({ ...pont(), ageMs: 900 });
    expect(service.vue('dev', METEO).retardMs).toBe(900);
  });

  it('chaque serveur a son état, sa file et ses regards', async () => {
    service.regarder('build', METEO);
    echanger(pont([module({ etat: { ciel: 'gris' } })]));
    await envoyer();
    const autre = echanger(pont(), 's9', 'build');
    expect(autre.pont.ordres).toEqual([]);
    expect(autre.pont.suivis).toHaveLength(1);
    expect(service.vue('build', METEO).etat).toBeNull();
    expect(echanger().pont.suivis).toEqual([]);
  });

  it('serveurs connus : la configuration, plus ceux qui ont parlé', () => {
    echanger(pont(), 's1', 'evenement');
    expect(service.serveursConnus()).toEqual(['dev', 'build', 'evenement']);
    expect(() => service.exigerServeur('evenement')).not.toThrow();
    expect(() => service.exigerServeur('__proto__')).toThrow(
      'Serveur introuvable.',
    );
  });

  // ─────────── Installation ───────────

  it('installation : inconnue, branchée, absente', () => {
    const lire = () => service.presence('dev', METEO).installation;
    expect(lire()).toBe('inconnu');
    echanger();
    expect(lire()).toBe('oui');
    echanger(pont([]));
    expect(lire()).toBe('absent');
  });

  it('ancien RebornConsole : dit au troisième échange sans pont, la console n’en souffre pas', async () => {
    for (let i = 1; i < ECHANGES_SANS_PONT; i++) {
      echanger(null);
      expect(service.presence('dev', METEO).installation).toBe('inconnu');
      expect(await code(envoyer())).toBe('409 ETAT_INCONNU');
    }
    expect(echanger(null).pont.version).toBe(1);
    expect(service.presence('dev', METEO)).toMatchObject({
      enLigne: true,
      installation: 'console_ancienne',
    });
    expect(await code(envoyer())).toBe('409 NON_INSTALLE');
    // Mis à jour et relancé.
    echanger(null, 's2');
    expect(service.presence('dev', METEO).installation).toBe('inconnu');
    echanger(pont(), 's2');
    expect(service.presence('dev', METEO).installation).toBe('oui');
  });

  it('serveur qui démarre : jamais pris pour un ancien RebornConsole ni pour un plugin absent', async () => {
    // Un échange part avant de savoir que l'API parle le pont ; les suivants,
    // chaque seconde, avant le premier tic du serveur.
    echanger(null);
    for (let i = 0; i < 3 * ECHANGES_SANS_PONT; i++) {
      echanger({ version: 1, pret: false, resultats: [] });
      expect(service.presence('dev', METEO).installation).toBe('inconnu');
    }
    expect(await code(envoyer())).toBe('409 ETAT_INCONNU');
    // Une réponse perdue en route ne suffit pas non plus.
    echanger(null);
    echanger(null);
    expect(service.presence('dev', METEO).installation).toBe('inconnu');
    echanger();
    expect(service.presence('dev', METEO).installation).toBe('oui');
  });

  it('pont pas prêt après une coupure : ce que l’on sait reste, l’issue compte', async () => {
    echanger(pont([module({ etat: { ciel: 'gris' } })]));
    const { id } = await envoyer();
    echanger();
    echanger({
      version: 1,
      pret: false,
      resultats: [{ id, etat: 'faite' }],
    });
    expect(service.vue('dev', METEO)).toMatchObject({
      installation: 'oui',
      etat: { ciel: 'gris' },
    });
    expect(await issues()).toEqual(['faite']);
  });

  it('un échange sans pont après une erreur réseau ne débranche rien', () => {
    echanger(pont([module({ etat: { ciel: 'gris' } })]));
    echanger(null);
    expect(service.vue('dev', METEO)).toMatchObject({
      installation: 'oui',
      etat: { ciel: 'gris' },
    });
  });

  // ─────────── Ordres ───────────

  it('ordre : au journal, puis redonné jusqu’à son résultat, soldé une seule fois', async () => {
    echanger();
    const envoi = await envoyer();
    expect(envoi).toEqual({
      id: expect.any(String) as string,
      action: 'pluie',
      expireA: DEBUT + EXPIRATION_MS,
    });
    expect(journal).toMatchObject([
      {
        actorId: 'u-Lea',
        action: 'meteo.pluie',
        targetEntity: 'meteo:dev',
        source: 'panel',
        metadata: { id: envoi.id, resume: 'Faire pleuvoir', force: 2 },
      },
    ]);
    const attendu = {
      id: envoi.id,
      module: 'meteo',
      action: 'pluie',
      donnees: { force: 2 },
      acteur: 'Lea',
      expireA: envoi.expireA,
    };
    expect(echanger()).toMatchObject({ presse: true });
    expect(echanger().pont.ordres).toEqual([attendu]);
    const [enCours] = await service.ordres('dev', METEO, 10);
    expect(enCours.etat).toBe('remise');

    const resultat = { id: envoi.id, etat: 'faite', detail: 'Il pleut.' };
    expect(echanger(pont([module()], [resultat, resultat]))).toEqual({
      pont: { version: 1, suivis: [], ordres: [] },
      presse: false,
    });
    // Rejoué, ou inventé : ignoré.
    echanger(pont([module()], [resultat, { id: 'autre', etat: 'faite' }]));
    expect(await issues()).toEqual(['faite']);
    expect(journal[1]).toMatchObject({
      actorId: 'u-Lea',
      targetEntity: 'meteo:dev',
      source: 'system',
      metadata: {
        id: envoi.id,
        action: 'pluie',
        issue: 'faite',
        detail: 'Il pleut.',
      },
    });
    expect(await service.ordres('dev', METEO, 10)).toEqual([
      {
        id: envoi.id,
        action: 'pluie',
        resume: 'Faire pleuvoir',
        acteur: 'Lea',
        t: DEBUT,
        etat: 'faite',
        detail: 'Il pleut.',
      },
    ]);
  });

  it('résultat dont le module est illisible : l’ordre est quand même soldé', async () => {
    echanger();
    const { id } = await envoyer();
    echanger(pont([{ module: '???' }], [{ id, etat: 'refusee' }]));
    expect(await issues()).toEqual(['refusee']);
  });

  it('ordre expiré : jamais remis, il ne part plus', async () => {
    echanger();
    await envoyer();
    avancer(EXPIRATION_MS);
    expect(echanger().pont.ordres).toEqual([]);
    expect(await issues()).toEqual(['expiree']);
  });

  it('ordre remis sans résultat : retiré à l’échéance, sans réponse 15 s après', async () => {
    echanger();
    const { id } = await envoyer();
    echanger();
    avancer(EXPIRATION_MS);
    expect(echanger()).toMatchObject({ pont: { ordres: [] }, presse: true });
    expect(await issues()).toEqual([]);
    // Un résultat tardif compte encore pendant ce délai.
    avancer(DELAI_RETOUR_MS - 1);
    echanger(pont([module()], [{ id, etat: 'faite' }]));
    expect(await issues()).toEqual(['faite']);

    await envoyer();
    echanger();
    avancer(EXPIRATION_MS + DELAI_RETOUR_MS);
    service.balayer();
    expect(await issues()).toEqual(['faite', 'sans_reponse']);
  });

  it('serveur redémarré : file vidée, état et détail oubliés', async () => {
    echanger(pont([module({ etat: { ciel: 'gris' }, detail: { villes: 3 } })]));
    await envoyer();
    echanger();
    await envoyer({ action: 'soleil' });
    expect(echanger(null, 's2').pont.ordres).toEqual([]);
    expect(await issues()).toEqual(['sans_reponse', 'expiree']);
    expect(service.vue('dev', METEO)).toMatchObject({
      installation: 'inconnu',
      etat: null,
      detail: null,
      empreinte: null,
    });
  });

  it('hors ligne, redémarré ou tombé pendant l’écriture : rien ne part', async () => {
    expect(await code(envoyer())).toBe('409 HORS_LIGNE');
    echanger();
    avancer(EN_LIGNE_MS);
    expect(await code(envoyer())).toBe('409 HORS_LIGNE');
    expect(journal).toEqual([]);

    echanger();
    ecrire = () => avancer(EN_LIGNE_MS);
    expect(await code(envoyer())).toBe('409 HORS_LIGNE');
    echanger();
    ecrire = () => void echanger(pont(), 's2');
    expect(await code(envoyer())).toBe('409 REDEMARRE');
    expect(echanger(pont(), 's2').pont.ordres).toEqual([]);
    expect(await issues()).toEqual(['expiree', 'expiree']);
    expect(await service.ordres('dev', METEO, 10)).toHaveLength(2);
  });

  it('journal en panne : 503, rien ne part ; la suite du journal continue', async () => {
    echanger();
    ecrire = () => {
      throw new Error('base coupée');
    };
    expect(await code(envoyer())).toBe('503 JOURNAL_INDISPONIBLE');
    expect(echanger().pont.ordres).toEqual([]);
    ecrire = () => undefined;
    await envoyer();
    expect(echanger().pont.ordres).toHaveLength(1);
  });

  it('file pleine : 20 ordres en attente au plus', async () => {
    echanger();
    for (let i = 0; i < ORDRES_MAX; i++) await envoyer();
    expect(await code(envoyer())).toBe('429 TROP_DE_DEMANDES');
    expect(echanger().pont.ordres).toHaveLength(ORDRES_MAX);
  });

  it('gros ordres : ce qui dépasse attend, dans l’ordre, la réponse reste lisible par le plugin', async () => {
    echanger();
    const ids: string[] = [];
    for (let i = 0; i < 8; i++) {
      const donnees = { t: 'x'.repeat(30_000) };
      ids.push((await envoyer({ donnees })).id);
    }
    const premiers = echanger().pont.ordres;
    expect(premiers.map((o) => o.id)).toEqual(ids.slice(0, 4));
    expect(octets(premiers)).toBeLessThan(ORDRES_OCTETS_MAX + 4096);
    // Les suivants partent dès que les premiers sont finis.
    const finis = premiers.map(({ id }) => ({ id, etat: 'faite' }));
    expect(
      echanger(pont([module()], finis)).pont.ordres.map((o) => o.id),
    ).toEqual(ids.slice(4));
  });

  it('débit : 20 ordres par minute et par compte, la pause a son propre compteur', () => {
    for (let i = 0; i < ORDRES_PAR_MINUTE; i++) service.compter('u-1', false);
    expect(() => service.compter('u-1', false)).toThrow(
      /^20 ordres par minute au plus : réessaie dans \d+ s\.$/,
    );
    expect(() => service.compter('u-2', false)).not.toThrow();
    for (let i = 0; i < URGENCES_PAR_MINUTE; i++) service.compter('u-1', true);
    expect(() => service.compter('u-1', true)).toThrow(/^10 ordres/);
    avancer(60_000);
    expect(() => service.compter('u-1', false)).not.toThrow();
  });

  // ─────────── Historique ───────────

  it('après un redémarrage de l’API : historique relu une fois au journal', async () => {
    echanger();
    const { id } = await envoyer();
    avancer(1000);
    await envoyer({ action: 'soleil', resume: 'Beau temps' });
    echanger(pont([module()], [{ id, etat: 'refusee', detail: 'Non.' }]));
    await file.aJour();

    service = creer();
    echanger();
    avancer(1000);
    await envoyer({ resume: 'Encore' });
    const lus = await service.ordres('dev', METEO, 10);
    expect(lus.map((o) => [o.resume, o.etat, o.detail, o.acteur])).toEqual([
      ['Encore', 'attente', null, 'Lea'],
      // Parti avant le redémarrage, sans issue écrite.
      ['Beau temps', 'sans_reponse', null, 'Lea'],
      ['Faire pleuvoir', 'refusee', 'Non.', 'Lea'],
    ]);
    const lectures = prisma.auditLog.findMany.mock.calls.length;
    expect(await service.ordres('dev', METEO, 1)).toHaveLength(1);
    expect(prisma.auditLog.findMany.mock.calls).toHaveLength(lectures);
    // Un autre serveur a le sien.
    expect(await service.ordres('build', METEO, 10)).toEqual([]);
  });

  it('journal illisible : ce qui est en mémoire se montre, l’appel suivant réessaie', async () => {
    echanger();
    await envoyer();
    prisma.auditLog.findMany.mockRejectedValueOnce(new Error('base coupée'));
    expect(await service.ordres('dev', METEO, 10)).toHaveLength(1);
    expect(await service.ordres('dev', METEO, 10)).toHaveLength(1);
    expect(prisma.auditLog.findMany.mock.calls.length).toBeGreaterThan(1);
  });
});
