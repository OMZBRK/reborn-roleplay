import { ExecutionContext, ForbiddenException } from '@nestjs/common';
import { Reflector } from '@nestjs/core';
import { Role } from '@prisma/client';
import { AdminController } from '../admin/admin.controller';
import { AvanceesController } from '../avancees/avancees.controller';
import { CarteController } from '../carte/carte.controller';
import { LumieresController } from '../carte/lumieres.controller';
import { MeteoController } from '../carte/meteo.controller';
import { CreaturesController } from '../creatures/creatures.controller';
import { FilesController } from '../files/files.controller';
import { WikiController } from '../wiki/wiki.controller';
import { DouaneAdminController } from '../douane/douane-admin.controller';
import { StaffMessagesController } from '../staff-messages/staff-messages.controller';
import { TransfertsController } from '../transferts/transferts.controller';
import { CAPACITES_KEY } from './capacite.decorator';
import { ORDRE_GRADES } from './capacites';
import { RolesGuard } from './roles.guard';

// Les gardes des routes concernées lisent la table des capacités : on fait
// passer chaque grade devant les vraies méthodes des contrôleurs (métadonnées
// posées par les décorateurs), sans démarrer Nest.

type Classe = { name: string; prototype: object };

function contexte(
  role: Role | null,
  classe: Classe,
  methode: string,
): ExecutionContext {
  const handler = (classe.prototype as Record<string, unknown>)[methode];
  if (typeof handler !== 'function') {
    throw new Error(`${classe.name}.${methode} n'existe pas`);
  }
  return {
    getHandler: () => handler,
    getClass: () => classe,
    switchToHttp: () => ({
      getRequest: () => ({
        user: role ? { sub: 'u1', uuid: 'x', role } : undefined,
      }),
    }),
  } as unknown as ExecutionContext;
}

const garde = new RolesGuard(new Reflector());

function passe(role: Role, classe: Classe, methode: string): boolean {
  try {
    return garde.canActivate(contexte(role, classe, methode));
  } catch (e) {
    if (e instanceof ForbiddenException) return false;
    throw e;
  }
}

function gradesQuiPassent(classe: Classe, methode: string): Role[] {
  return ORDRE_GRADES.filter((r) => passe(r, classe, methode));
}

const DIRECTION = [Role.ADMIN, Role.OWNER];
const RESPONSABLE_ET_PLUS = [Role.RESPONSABLE, ...DIRECTION];
const MODERATEUR_ET_PLUS = [Role.MODERATOR, ...RESPONSABLE_ET_PLUS];
const RECRUTEMENT = [Role.WHITELIST_REVIEWER, ...MODERATEUR_ET_PLUS];
const STAFF = [
  Role.TESTEUR,
  Role.BUILDER,
  Role.GRAPHISTE,
  Role.SCENARISTE,
  Role.COMMUNITY_MANAGER,
  Role.ANIMATEUR,
  Role.GAME_DESIGNER,
  Role.HELPER,
  Role.MODELISATEUR,
  Role.DEVELOPPEUR,
  ...RECRUTEMENT,
];

describe('gardes — fichiers du serveur', () => {
  it.each(['list', 'read'])('%s : grades qui ont une zone de fichiers', (m) => {
    expect(gradesQuiPassent(FilesController as Classe, m)).toEqual([
      Role.BUILDER,
      Role.GRAPHISTE,
      Role.MODELISATEUR,
      Role.DEVELOPPEUR,
      Role.ADMIN,
      Role.OWNER,
    ]);
  });

  it.each([
    'write',
    'upload',
    'remove',
    'mkdir',
    'move',
    'reload',
    'createAnimatedItem',
  ])('%s : ceux qui écrivent, jamais le builder', (m) => {
    expect(gradesQuiPassent(FilesController as Classe, m)).toEqual([
      Role.GRAPHISTE,
      Role.MODELISATEUR,
      Role.DEVELOPPEUR,
      Role.ADMIN,
      Role.OWNER,
    ]);
  });

  it('les racines et les cibles de rechargement restent lisibles par tout le staff', () => {
    for (const m of ['scopes', 'reloadTargets']) {
      expect(gradesQuiPassent(FilesController as Classe, m)).toEqual(STAFF);
    }
  });
});

describe('gardes — panel /admin', () => {
  const A = AdminController as Classe;

  it('fiche et recherche joueur : animateur et modération, sans les grades techniques', () => {
    for (const m of ['getPlayer', 'searchPlayers', 'personnagesJoueur']) {
      expect(gradesQuiPassent(A, m)).toEqual([
        Role.ANIMATEUR,
        Role.HELPER,
        ...RECRUTEMENT,
      ]);
    }
  });

  it('équipe et table des grades : modérateur et au-dessus', () => {
    expect(gradesQuiPassent(A, 'listerEquipe')).toEqual(MODERATEUR_ET_PLUS);
    expect(gradesQuiPassent(A, 'listerGrades')).toEqual(MODERATEUR_ET_PLUS);
  });

  it('IP d’un joueur : direction seulement', () => {
    expect(gradesQuiPassent(A, 'ipJoueur')).toEqual(DIRECTION);
  });

  it('connexions suspectes et IP de l’une d’elles : direction seulement', () => {
    expect(gradesQuiPassent(A, 'listAnomalies')).toEqual(DIRECTION);
    expect(gradesQuiPassent(A, 'ipAnomalie')).toEqual(DIRECTION);
  });

  it('tickets : modération, et ceux qui traitent les « Bug » (catégorie vérifiée ensuite)', () => {
    for (const m of [
      'listTickets',
      'getTicket',
      'setTicketStatus',
      'postTicketMessage',
      'claimTicket',
      'releaseTicket',
    ]) {
      expect(gradesQuiPassent(A, m)).toEqual([
        Role.TESTEUR,
        Role.GAME_DESIGNER,
        Role.HELPER,
        Role.DEVELOPPEUR,
        ...RECRUTEMENT,
      ]);
    }
  });

  it('candidatures : recrutement ; remise à zéro : direction', () => {
    for (const m of [
      'listWhitelist',
      'getWhitelist',
      'postWhitelistMessage',
      'claimWhitelist',
      'releaseWhitelist',
      'ecouterVoix',
      'decideWhitelistPart',
      'notePriveeEcrit',
      'exigerNouvelOral',
    ]) {
      expect(gradesQuiPassent(A, m)).toEqual(RECRUTEMENT);
    }
    expect(gradesQuiPassent(A, 'resetWhitelist')).toEqual(DIRECTION);
  });

  it('douane et anciens créneaux : recrutement', () => {
    for (const m of [
      'listerExaminateurs',
      'listOralSlots',
      'openOralSlots',
      'cancelOralSlot',
      'markOralSlotDone',
    ]) {
      expect(gradesQuiPassent(A, m)).toEqual(RECRUTEMENT);
    }
  });

  it('sécurité, grades : direction ; journal : responsable aussi', () => {
    for (const m of ['listAnomalies', 'ackAnomaly', 'changePlayerRole']) {
      expect(gradesQuiPassent(A, m)).toEqual(DIRECTION);
    }
    expect(gradesQuiPassent(A, 'listAudit')).toEqual(RESPONSABLE_ET_PLUS);
  });

  it('accueil et prises : tout le staff, jamais un joueur', () => {
    expect(gradesQuiPassent(A, 'dashboard')).toEqual(STAFF);
    expect(gradesQuiPassent(A, 'myInbox')).toEqual(STAFF);
  });

  it('chaque route du contrôleur porte une capacité (propre ou de classe)', () => {
    const methodes = Object.getOwnPropertyNames(A.prototype).filter(
      (m) => m !== 'constructor',
    );
    const deClasse = Reflect.getMetadata(CAPACITES_KEY, A) as
      | string[]
      | undefined;
    expect(deClasse).toEqual(['panel.acceder']);
    for (const m of methodes) {
      expect(passe(Role.PLAYER, A, m)).toBe(false);
      expect(passe(Role.WHITELISTED, A, m)).toBe(false);
    }
  });
});

describe('gardes — créatures (CREATURES.md §5.2)', () => {
  const C = CreaturesController as Classe;

  it('voir et mettre en pause : tous ceux qui ont la page', () => {
    for (const m of ['lister', 'voir', 'ordres', 'pause']) {
      expect(gradesQuiPassent(C, m)).toEqual([
        Role.ANIMATEUR,
        Role.GAME_DESIGNER,
        Role.DEVELOPPEUR,
        ...MODERATEUR_ET_PLUS,
      ]);
    }
  });

  it('faire apparaître et retirer : animateur, modérateur et au-dessus', () => {
    for (const m of ['apparaitre', 'retirer']) {
      expect(gradesQuiPassent(C, m)).toEqual([
        Role.ANIMATEUR,
        ...MODERATEUR_ET_PLUS,
      ]);
    }
  });

  it('régler : game designer, développeur, responsable et au-dessus', () => {
    for (const m of ['plafonds', 'mondes', 'regles']) {
      expect(gradesQuiPassent(C, m)).toEqual([
        Role.GAME_DESIGNER,
        Role.DEVELOPPEUR,
        ...RESPONSABLE_ET_PLUS,
      ]);
    }
  });
});

describe('gardes — carte, météo et lumières', () => {
  it.each([CarteController, MeteoController, LumieresController] as Classe[])(
    '%p : tous ceux qui ont la page voient tout',
    (C) => {
      for (const m of ['lister', 'voir', 'ordres']) {
        expect(gradesQuiPassent(C, m)).toEqual([
          Role.BUILDER,
          Role.ANIMATEUR,
          Role.GAME_DESIGNER,
          Role.DEVELOPPEUR,
          ...MODERATEUR_ET_PLUS,
        ]);
      }
    },
  );

  it.each([
    [
      CarteController as Classe,
      ['dessiner', 'arreter'],
      [Role.DEVELOPPEUR, ...RESPONSABLE_ET_PLUS],
    ],
    [
      MeteoController as Classe,
      ['poser', 'modifier', 'retirer', 'globale', 'monde'],
      [Role.ANIMATEUR, ...MODERATEUR_ET_PLUS],
    ],
    [
      LumieresController as Classe,
      ['poser', 'modifier', 'allumer', 'retirer', 'verifier'],
      [Role.BUILDER, Role.ANIMATEUR, ...MODERATEUR_ET_PLUS],
    ],
  ])('%p : chaque ordre a ses grades', (C, ordres, grades) => {
    const propres = Object.getOwnPropertyNames(C.prototype);
    expect(propres).toEqual(['constructor', ...ordres]);
    for (const m of ordres) expect(gradesQuiPassent(C, m)).toEqual(grades);
  });
});

describe('gardes — wiki, transferts, avancées, séances de douane, annonces Discord', () => {
  it('wiki : tout le staff lit et écrit, scénariste et modérateur suppriment', () => {
    const W = WikiController as Classe;
    for (const m of ['listEntries', 'updateEntry', 'createIdea']) {
      expect(gradesQuiPassent(W, m)).toEqual(STAFF);
    }
    expect(gradesQuiPassent(W, 'deleteEntry')).toEqual([
      Role.SCENARISTE,
      ...MODERATEUR_ET_PLUS,
    ]);
  });

  it.each([
    ['transferts', TransfertsController as Classe, 9],
    ['avancées', AvanceesController as Classe, 5],
  ])(
    '%s : tout le staff, jamais un joueur (qui touche quoi : le service)',
    (_nom, C, nombre) => {
      const methodes = Object.getOwnPropertyNames(C.prototype).filter(
        (m) => m !== 'constructor',
      );
      expect(methodes).toHaveLength(nombre);
      for (const m of methodes) expect(gradesQuiPassent(C, m)).toEqual(STAFF);
    },
  );

  it('séances de douane : recrutement', () => {
    const D = DouaneAdminController as Classe;
    expect(gradesQuiPassent(D, 'lister')).toEqual(RECRUTEMENT);
    expect(gradesQuiPassent(D, 'creer')).toEqual(RECRUTEMENT);
  });

  it('annonces : builder (son salon, vérifié par le service), community manager, responsable, direction', () => {
    expect(
      gradesQuiPassent(StaffMessagesController as Classe, 'create'),
    ).toEqual([Role.BUILDER, Role.COMMUNITY_MANAGER, ...RESPONSABLE_ET_PLUS]);
  });

  it('sans utilisateur : refus', () => {
    expect(() =>
      garde.canActivate(contexte(null, FilesController as Classe, 'list')),
    ).toThrow('Authentification requise.');
  });
});
