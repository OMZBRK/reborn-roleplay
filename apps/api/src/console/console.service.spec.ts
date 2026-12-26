import { HttpException, Logger } from '@nestjs/common';
import { Role } from '@prisma/client';
import { randomUUID } from 'node:crypto';
import type { LogInput } from '../audit/audit.service';
import type { RequestUser } from '../auth/current-user.decorator';
import {
  DELAI_RETOUR_MS,
  EN_LIGNE_MS,
  EXPIRATION_MS,
  REGARD_MS,
} from '../pont/pont.delais';
import { JournalServeurs } from '../pont/pont.journal';
import { PontService } from '../pont/pont.service';
import {
  COMMANDES_PAR_MINUTE,
  ConsoleService,
  FILE_MAX,
  TAMPON_LIGNES,
} from './console.service';
import type { EchangeConsoleDto } from './dto/console.dto';

const DEBUT = new Date('2026-12-25T12:00:00Z').getTime();
const SESSION = randomUUID();

const omar = { sub: 'u-omar', uuid: 'x', role: Role.OWNER, mfa: true };
const lea = { sub: 'u-lea', uuid: 'y', role: Role.BUILDER, mfa: true };

describe('ConsoleService', () => {
  /** Journal d'audit simulé : ce que le service écrit est ce qu'il relit. */
  let journal: Array<LogInput & { createdAt: Date }>;
  let doubleAuth: boolean;
  /** Écriture stricte du journal : remplacée pour simuler une panne ou une lenteur. */
  let ecrire: () => Promise<void>;
  let service: ConsoleService;
  const findUnique = jest.fn(({ where }: { where: { id: string } }) =>
    Promise.resolve({
      twoFactorEnabled: doubleAuth,
      minecraftUsername: where.id.replace('u-', ''),
    }),
  );

  beforeEach(() => {
    jest.useFakeTimers({ now: DEBUT, doNotFake: ['nextTick', 'setImmediate'] });
    findUnique.mockClear();
    journal = [];
    doubleAuth = true;
    ecrire = () => Promise.resolve();
    const prisma = {
      user: { findUnique },
      auditLog: {
        findMany: jest.fn(
          ({
            where,
            take,
          }: {
            where: {
              action: string;
              targetEntity: string;
              createdAt?: { gte: Date };
            };
            take?: number;
          }) =>
            Promise.resolve(
              journal
                .filter(
                  (e) =>
                    e.action === where.action &&
                    e.targetEntity === where.targetEntity &&
                    e.createdAt >= (where.createdAt?.gte ?? new Date(0)),
                )
                .reverse()
                .slice(0, take)
                .map((e) => ({
                  metadata: e.metadata,
                  createdAt: e.createdAt,
                  actor: { minecraftUsername: e.actorId.replace('u-', '') },
                })),
            ),
        ),
      },
    };
    const log = async (e: LogInput) => {
      await Promise.resolve();
      journal.push({ ...e, createdAt: new Date() });
    };
    const audit = {
      log,
      logStrict: async (e: LogInput) => {
        await ecrire();
        await log(e);
      },
    };
    const signature = { serveursConnus: ['dev', 'build'] };
    const file = new JournalServeurs(audit as never);
    service = new ConsoleService(
      prisma as never,
      file,
      signature as never,
      new PontService(prisma as never, file, signature as never),
    );
  });

  afterEach(() => jest.useRealTimers());

  const avancer = (ms: number) => jest.setSystemTime(Date.now() + ms);

  function echanger(o: Partial<EchangeConsoleDto> = {}, serveur = 'dev') {
    return service.echanger(
      {
        protocole: 1,
        session: SESSION,
        etat: { tps: 20, joueurs: 3 },
        lignes: [],
        resultats: [],
        ...o,
      },
      serveur,
    );
  }

  const lignes = (de: number, a: number) =>
    Array.from({ length: a - de + 1 }, (_, i) => ({
      n: de + i,
      t: DEBUT,
      niveau: 'INFO',
      source: 'Test',
      texte: `ligne ${de + i}`,
    }));

  const issues = () =>
    journal
      .filter((e) => e.action === 'console.issue')
      .map((e) => (e.metadata as { issue: string }).issue);

  /** Erreur HTTP levée par une promesse : statut et corps. */
  async function erreur(p: Promise<unknown>) {
    const e = await p.then(
      () => null,
      (err: HttpException) => err,
    );
    expect(e).toBeInstanceOf(HttpException);
    return { statut: e!.getStatus(), corps: e!.getResponse() };
  }

  // ── Qui voit quoi ─────────────────────────────────────────────────────

  it('liste : les serveurs du grade seulement, jamais vus = hors ligne', async () => {
    expect((await service.lister(omar)).serveurs.map((s) => s.id)).toEqual([
      'dev',
      'build',
    ]);
    const { serveurs } = await service.lister(lea);
    expect(serveurs).toHaveLength(1);
    expect(serveurs[0]).toMatchObject({
      id: 'build',
      enLigne: false,
      derniereNouvelle: null,
      etat: null,
    });
  });

  it('liste : dit si cette session peut envoyer, et sinon quoi faire', async () => {
    const etat = async (user: RequestUser) => {
      const { peutExecuter, raison } = await service.lister(user);
      return [peutExecuter, raison];
    };
    expect(await etat(omar)).toEqual([true, null]);
    expect(await etat({ ...omar, mfa: false })).toEqual([false, 'a_refaire']);
    doubleAuth = false;
    expect(await etat(omar)).toEqual([false, 'a_activer']);
  });

  it('serveur hors de son grade ou inconnu : le même 404 sur chaque route', async () => {
    echanger();
    for (const id of ['dev', 'inconnu', '__proto__']) {
      expect(() => service.lignes(lea.role, id, {})).toThrow(
        'Serveur introuvable.',
      );
      for (const p of [
        service.historique(lea.role, id, 50),
        service.envoyer(lea, id, { commande: 'list' }),
      ]) {
        expect((await erreur(p)).statut).toBe(404);
      }
    }
    expect(findUnique).not.toHaveBeenCalled();
  });

  it('un serveur qui parle sans être dans la configuration apparaît', async () => {
    echanger({}, 'prod');
    expect((await service.lister(omar)).serveurs.map((s) => s.id)).toContain(
      'prod',
    );
  });

  it('en ligne tant que la dernière nouvelle a moins de 15 s ; état gardé ensuite', () => {
    echanger();
    avancer(EN_LIGNE_MS - 1);
    expect(service.lignes(omar.role, 'dev', {}).enLigne).toBe(true);
    avancer(1);
    expect(service.lignes(omar.role, 'dev', {})).toMatchObject({
      enLigne: false,
      derniereNouvelle: DEBUT,
      etat: { tps: 20, joueurs: 3, mspt: null, version: null },
    });
  });

  // ── Lignes ────────────────────────────────────────────────────────────

  it('n’écoute que si quelqu’un regarde, et ralentit sinon', () => {
    expect(echanger()).toMatchObject({ ecoute: false, prochainMs: 5000 });
    service.lignes(omar.role, 'dev', {});
    expect(echanger()).toMatchObject({ ecoute: true, prochainMs: 1000 });
    // Un autre serveur n'est pas concerné.
    expect(echanger({}, 'build').ecoute).toBe(false);
    avancer(REGARD_MS);
    expect(echanger()).toMatchObject({ ecoute: false, prochainMs: 5000 });
  });

  it('lignes : reprise à la dernière connue, doublons écartés, page servie depuis son numéro', () => {
    expect(echanger().depuis).toBe(0);
    expect(echanger({ lignes: lignes(1, 5) }).depuis).toBe(5);
    expect(echanger({ lignes: lignes(4, 8) }).depuis).toBe(8);
    const tout = service.lignes(omar.role, 'dev', {});
    expect(tout.session).toBe(SESSION);
    expect(tout.lignes.map((l) => l.n)).toEqual([1, 2, 3, 4, 5, 6, 7, 8]);
    const suite = { apres: 6, session: SESSION };
    expect(
      service.lignes(omar.role, 'dev', suite).lignes.map((l) => l.n),
    ).toEqual([7, 8]);
    // Numéro d'une autre session : il ne vaut plus rien, tout est rendu.
    expect(
      service.lignes(omar.role, 'dev', { apres: 6, session: randomUUID() })
        .lignes,
    ).toHaveLength(8);
  });

  it('lignes masquées et bornées ; une ligne illisible est écartée seule', () => {
    echanger({
      lignes: [
        {
          n: 1,
          t: 5,
          niveau: 'WARN',
          source: 'Paper',
          texte: 'x'.repeat(3000),
        },
        { n: 'deux', texte: 'perdue' },
        { n: 3, texte: '\u001b[31mOmar[/192.0.2.7:1] /login abc\u0000' },
      ],
    });
    const [longue, masquee, ...reste] = service.lignes(
      omar.role,
      'dev',
      {},
    ).lignes;
    expect(reste).toEqual([]);
    expect(longue.texte).toHaveLength(2000);
    expect(longue).toMatchObject({ t: 5, niveau: 'WARN', source: 'Paper' });
    expect(masquee).toMatchObject({
      niveau: 'INFO',
      texte: 'Omar[/[ip masquée]:1] /login [masqué]',
    });
  });

  it('tampon borné : les plus anciennes sortent, `depuis` suit la dernière', () => {
    for (let de = 1; de <= TAMPON_LIGNES + 400; de += 200) {
      echanger({ lignes: lignes(de, de + 199) });
    }
    const recues = service.lignes(omar.role, 'dev', {}).lignes;
    expect(recues).toHaveLength(TAMPON_LIGNES);
    expect(recues[0].n).toBe(401);
    expect(echanger().depuis).toBe(TAMPON_LIGNES + 400);
  });

  it('redémarrage : nouveau tampon, l’écoute continue', () => {
    service.lignes(omar.role, 'dev', {});
    echanger({ lignes: lignes(1, 5) });
    const session = randomUUID();
    expect(echanger({ session })).toMatchObject({ depuis: 0, ecoute: true });
    expect(service.lignes(omar.role, 'dev', {})).toMatchObject({
      session,
      lignes: [],
    });
  });

  // ── Commandes ─────────────────────────────────────────────────────────

  it('envoi, remise, issue : tout est au journal, dans l’ordre', async () => {
    echanger();
    const { id, commande, expireA } = await service.envoyer(omar, 'dev', {
      commande: '/  Say bonjour 192.0.2.7',
    });
    expect(commande).toBe('say bonjour 192.0.2.7');
    expect(expireA).toBe(DEBUT + EXPIRATION_MS);
    const etat = async () =>
      (await service.historique(omar.role, 'dev', 50)).commandes[0];
    expect(await etat()).toEqual({
      id,
      commande: 'say bonjour [ip masquée]',
      acteur: 'omar',
      t: DEBUT,
      etat: 'attente',
      detail: null,
    });

    // Remise, et redonnée tant que l'issue n'est pas revenue.
    const attendue = {
      id,
      commande,
      acteur: 'omar',
      proprietaire: omar.role === Role.OWNER,
      expireA,
    };
    avancer(1000);
    // L'heure de l'API voyage avec l'expiration : le serveur en tire le reste.
    expect(echanger()).toMatchObject({
      commandes: [attendue],
      maintenant: DEBUT + 1000,
    });
    expect(echanger().commandes).toEqual([attendue]);
    expect((await etat()).etat).toBe('remise');

    const resultats = [{ id, etat: 'faite', detail: 'token=abc' }];
    expect(echanger({ resultats }).commandes).toEqual([]);
    expect(await etat()).toMatchObject({
      etat: 'faite',
      detail: 'token=[masqué]',
    });
    echanger({ resultats }); // redonnée : déjà soldée, rien de plus au journal
    await service.historique(omar.role, 'dev', 1);
    expect(journal.map((e) => [e.action, e.actorId, e.source])).toEqual([
      ['console.commande', 'u-omar', 'panel'],
      ['console.issue', 'u-omar', 'system'],
    ]);
    expect(JSON.stringify(journal)).not.toContain('192.0.2.7');
  });

  it('chaque issue du plugin est gardée ; une issue inconnue du contrat est ignorée', async () => {
    echanger();
    for (const etat of [
      'refusee',
      'inconnue',
      'mal_ecrite',
      'erreur',
      'nouvelle',
    ]) {
      const { id } = await service.envoyer(omar, 'dev', { commande: 'list' });
      echanger({ resultats: [{ id, etat }] });
    }
    const { commandes } = await service.historique(omar.role, 'dev', 50);
    expect(commandes.map((c) => c.etat)).toEqual([
      'remise',
      'erreur',
      'mal_ecrite',
      'inconnue',
      'refusee',
    ]);
    expect(
      (await service.historique(omar.role, 'dev', 2)).commandes,
    ).toHaveLength(2);
  });

  it('jamais remise après 30 s : expirée', async () => {
    echanger();
    await service.envoyer(omar, 'dev', { commande: 'list' });
    avancer(EXPIRATION_MS);
    expect(echanger().commandes).toEqual([]);
    await service.historique(omar.role, 'dev', 1);
    expect(issues()).toEqual(['expiree']);
  });

  it('remise sans retour : plus redonnée après 30 s, sans réponse après 45 s', async () => {
    echanger();
    await service.envoyer(omar, 'dev', { commande: 'list' });
    expect(echanger().commandes).toHaveLength(1);
    avancer(EXPIRATION_MS);
    expect(echanger().commandes).toEqual([]);
    service.balayer();
    await service.historique(omar.role, 'dev', 1);
    expect(issues()).toEqual([]);
    avancer(DELAI_RETOUR_MS);
    service.balayer(); // serveur muet : la tâche planifiée suffit
    const { commandes } = await service.historique(omar.role, 'dev', 1);
    expect(commandes[0].etat).toBe('sans_reponse');
    expect(issues()).toEqual(['sans_reponse']);
  });

  it('redémarrage du serveur : rien n’est exécuté après coup', async () => {
    echanger();
    await service.envoyer(omar, 'dev', { commande: 'stop', confirme: true });
    echanger();
    await service.envoyer(omar, 'dev', { commande: 'list' });
    expect(echanger({ session: randomUUID() }).commandes).toEqual([]);
    await service.historique(omar.role, 'dev', 1);
    expect(issues()).toEqual(['sans_reponse', 'expiree']);
  });

  it('sans double authentification : 403, relue à chaque envoi', async () => {
    echanger();
    await service.envoyer(omar, 'dev', { commande: 'list' });
    doubleAuth = false;
    const e = await erreur(
      service.envoyer(omar, 'dev', { commande: 'stop', confirme: true }),
    );
    expect(e).toMatchObject({
      statut: 403,
      corps: { code: 'DOUBLE_AUTH_REQUISE', raison: 'a_activer' },
    });
    expect(findUnique).toHaveBeenCalledTimes(2);
    expect(echanger().commandes).toHaveLength(1);
  });

  // Un jeton du launcher ou une session ouverte sans code : le compte a bien la
  // double authentification, cette session non.
  it('session ouverte sans code : 403 « à refaire », rien ne part', async () => {
    echanger();
    for (const mfa of [false, undefined]) {
      expect(
        await erreur(
          service.envoyer({ ...omar, mfa }, 'dev', {
            commande: 'stop',
            confirme: true,
          }),
        ),
      ).toMatchObject({
        statut: 403,
        corps: { code: 'DOUBLE_AUTH_REQUISE', raison: 'a_refaire' },
      });
    }
    expect(journal).toEqual([]);
    expect(echanger().commandes).toEqual([]);
  });

  it('journal en panne : 503, la commande ne part pas ; le suivant repart', async () => {
    jest.spyOn(Logger.prototype, 'error').mockImplementation(() => undefined);
    echanger();
    ecrire = () => Promise.reject(new Error('base indisponible'));
    const e = await erreur(
      service.envoyer(omar, 'dev', { commande: 'stop', confirme: true }),
    );
    expect(e.statut).toBe(503);
    expect(echanger().commandes).toEqual([]);
    ecrire = () => Promise.resolve();
    await service.envoyer(omar, 'dev', { commande: 'list' });
    expect(echanger().commandes).toHaveLength(1);
    expect(journal).toHaveLength(1);
  });

  it('journal lent : la commande attend sa trace, puis a ses 30 s entières', async () => {
    echanger();
    let finir = () => {};
    ecrire = () => new Promise((ok) => (finir = ok));
    const envoi = service.envoyer(omar, 'dev', { commande: 'list' });
    await new Promise(setImmediate);
    expect(echanger().commandes).toEqual([]);
    avancer(2000);
    finir();
    expect((await envoi).expireA).toBe(DEBUT + 2000 + EXPIRATION_MS);
    expect(echanger().commandes).toHaveLength(1);
  });

  it('serveur redémarré ou perdu pendant l’écriture du journal : 409, issue « expiree »', async () => {
    for (const pendant of [
      () => void echanger({ session: randomUUID() }),
      () => avancer(EN_LIGNE_MS),
    ]) {
      journal = [];
      echanger();
      let finir = () => {};
      ecrire = () => new Promise((ok) => (finir = ok));
      const envoi = erreur(
        service.envoyer(omar, 'dev', { commande: 'stop', confirme: true }),
      );
      await new Promise(setImmediate);
      pendant();
      finir();
      expect((await envoi).statut).toBe(409);
      const { commandes } = await service.historique(omar.role, 'dev', 1);
      expect(commandes[0].etat).toBe('expiree');
    }
  });

  it('commande sensible : 409 à confirmer, puis envoyée', async () => {
    echanger();
    for (const confirme of [undefined, false]) {
      expect(
        await erreur(
          service.envoyer(omar, 'dev', { commande: 'kick @a', confirme }),
        ),
      ).toMatchObject({ statut: 409, corps: { code: 'CONFIRMATION_REQUISE' } });
    }
    expect(echanger().commandes).toEqual([]);
    await service.envoyer(omar, 'dev', { commande: 'kick @a', confirme: true });
    expect(echanger().commandes).toHaveLength(1);
  });

  it('commande refusée : 403, essai au journal, rien en file ; confirmer ne change rien', async () => {
    echanger({}, 'build');
    const e = await erreur(
      service.envoyer(lea, 'build', {
        commande: 'minecraft:op lea',
        confirme: true,
      }),
    );
    expect(e.statut).toBe(403);
    expect(journal).toMatchObject([
      {
        action: 'console.refus',
        actorId: 'u-lea',
        targetEntity: 'console:build',
        metadata: { commande: 'minecraft:op lea' },
      },
    ]);
    expect(echanger({}, 'build').commandes).toEqual([]);
  });

  it('commande mal écrite : 400, sans trace au journal', async () => {
    echanger();
    expect(
      (await erreur(service.envoyer(omar, 'dev', { commande: 'list\nop x' })))
        .statut,
    ).toBe(400);
    expect(journal).toEqual([]);
  });

  it('serveur hors ligne ou jamais vu : 409, rien en file', async () => {
    expect(
      (await erreur(service.envoyer(omar, 'dev', { commande: 'list' }))).statut,
    ).toBe(409);
    echanger();
    avancer(EN_LIGNE_MS);
    expect(
      (await erreur(service.envoyer(omar, 'dev', { commande: 'list' }))).statut,
    ).toBe(409);
    expect(journal).toEqual([]);
    expect(echanger().commandes).toEqual([]);
  });

  it('20 commandes par minute et par compte, essais refusés compris', async () => {
    echanger();
    echanger({}, 'build');
    for (let i = 0; i < COMMANDES_PAR_MINUTE - 1; i++) {
      await service.envoyer(omar, 'dev', { commande: 'list' });
    }
    // Une demande de confirmation ne compte pas.
    await erreur(service.envoyer(omar, 'dev', { commande: 'stop' }));
    await service.envoyer(omar, 'build', { commande: 'list' });
    expect(
      (await erreur(service.envoyer(omar, 'dev', { commande: 'list' }))).statut,
    ).toBe(429);
    // Le compteur est par compte.
    await service.envoyer(lea, 'build', { commande: 'list' });
    for (let i = 0; i < COMMANDES_PAR_MINUTE - 1; i++) {
      await erreur(service.envoyer(lea, 'build', { commande: 'stop' }));
    }
    expect(
      (await erreur(service.envoyer(lea, 'build', { commande: 'stop' })))
        .statut,
    ).toBe(429);
  });

  it('file de 50 commandes au plus par serveur', async () => {
    echanger();
    for (let i = 0; i < FILE_MAX; i++) {
      const compte = { ...omar, sub: `u-${i % 5}` };
      await service.envoyer(compte, 'dev', { commande: 'list' });
    }
    const e = await erreur(service.envoyer(omar, 'dev', { commande: 'list' }));
    expect(e.statut).toBe(429);
    expect(echanger().commandes).toHaveLength(FILE_MAX);
  });
});
