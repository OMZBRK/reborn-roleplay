import { Role, TicketCategory } from '@prisma/client';
import { SCOPES, ZONES_FICHIERS } from '../files/files.scopes';
import {
  aCapacite,
  CAPACITES_FIXES,
  capacitesDe,
  gradesAyant,
  LIBELLES_GRADES,
  messageRefus,
  ORDRE_GRADES,
  peutTraiterTicket,
} from './capacites';
import type { Capacite } from './capacites';

// Matrice des capacités du panel (PANEL_V2 §3.3, validée le 25/10 ; grades de
// l'équipe et console : PANEL_V3 §5 et §6.3). Ce test fige la table grade par grade : toute ouverture ou fermeture d'un accès doit
// passer par ici, en connaissance de cause.

const STAFF_COMMUN: Capacite[] = [
  'panel.acceder',
  'pilotage.voir',
  'wiki.editer',
  'transferts.utiliser',
];
const CONSOLE: Capacite[] = ['console.voir', 'console.executer'];
/** Créatures (CREATURES.md §5.1). */
const CREATURES_POSER: Capacite[] = ['creatures.voir', 'creatures.poser'];
const CREATURES_REGLER: Capacite[] = ['creatures.voir', 'creatures.regler'];
/** Carte, météo et lumières. */
const CARTE_POSER: Capacite[] = ['carte.voir', 'meteo.poser', 'lumieres.poser'];
const RECRUTEUR: Capacite[] = [
  ...STAFF_COMMUN,
  'joueurs.voir',
  'candidatures.relire',
  'douane.organiser',
  'douane.examiner',
  'tickets.traiter',
  'tickets.bug',
  'sanctions.voir',
];
const MODERATEUR: Capacite[] = [
  ...RECRUTEUR,
  'pilotage.analyses',
  'sanctions.poser',
  'wiki.supprimer',
  'reponses-types.gerer',
  'equipe.voir',
  ...CONSOLE,
  ...CREATURES_POSER,
  ...CARTE_POSER,
];
const RESPONSABLE: Capacite[] = [
  ...MODERATEUR,
  'prises.forcer',
  'audit.voir',
  'discord.publier',
  'creatures.regler',
  'carte.dessiner',
];
const ZONES_DEV: Capacite[] = [
  'fichiers.nexo',
  'fichiers.creator',
  'fichiers.magicspells',
  'fichiers.mythicmobs',
  'fichiers.modelengine',
  'fichiers.emotes',
  'fichiers.abilities',
];
const ADMIN: Capacite[] = [
  ...RESPONSABLE,
  'pilotage.demographie',
  'joueurs.ip',
  'grades.changer',
  'candidatures.reinitialiser',
  'securite.voir',
  'publications.gerer',
  'transferts.gerer',
  ...ZONES_DEV,
  'fichiers.plugins',
  'fichiers.ecrire',
];

const ATTENDU: Record<Role, Capacite[]> = {
  [Role.PLAYER]: [],
  [Role.WHITELISTED]: [],
  [Role.TESTEUR]: [...STAFF_COMMUN, 'tickets.bug'],
  [Role.BUILDER]: [
    ...STAFF_COMMUN,
    ...CONSOLE,
    'carte.voir',
    'lumieres.poser',
    'discord.build',
    'fichiers.nexo',
  ],
  [Role.GRAPHISTE]: [
    ...STAFF_COMMUN,
    'fichiers.nexo',
    'fichiers.creator',
    'fichiers.ecrire',
  ],
  [Role.SCENARISTE]: [...STAFF_COMMUN, 'wiki.supprimer'],
  [Role.COMMUNITY_MANAGER]: [
    ...STAFF_COMMUN,
    'discord.publier',
    'pilotage.analyses',
  ],
  [Role.ANIMATEUR]: [
    ...STAFF_COMMUN,
    'joueurs.voir',
    'sanctions.voir',
    ...CREATURES_POSER,
    ...CARTE_POSER,
  ],
  [Role.GAME_DESIGNER]: [
    ...STAFF_COMMUN,
    'tickets.bug',
    'pilotage.analyses',
    ...CREATURES_REGLER,
    'carte.voir',
  ],
  [Role.HELPER]: [
    ...STAFF_COMMUN,
    'joueurs.voir',
    'tickets.traiter',
    'tickets.bug',
    'sanctions.voir',
  ],
  [Role.MODELISATEUR]: [
    ...STAFF_COMMUN,
    'fichiers.nexo',
    'fichiers.creator',
    'fichiers.emotes',
    'fichiers.ecrire',
  ],
  [Role.DEVELOPPEUR]: [
    ...STAFF_COMMUN,
    'tickets.bug',
    ...CONSOLE,
    ...CREATURES_REGLER,
    'carte.voir',
    'carte.dessiner',
    ...ZONES_DEV,
    'fichiers.ecrire',
  ],
  [Role.WHITELIST_REVIEWER]: RECRUTEUR,
  [Role.MODERATOR]: MODERATEUR,
  [Role.RESPONSABLE]: RESPONSABLE,
  [Role.ADMIN]: ADMIN,
  [Role.OWNER]: [...ADMIN, 'pilotage.revenus', 'fichiers.racine'],
};

const tri = (l: readonly string[]) => [...l].sort();

describe('capacités — matrice par grade', () => {
  it.each(Object.values(Role))('%s a exactement ses capacités', (role) => {
    expect(tri(capacitesDe(role))).toEqual(tri(ATTENDU[role]));
  });

  it('chaque capacité fixe sert au moins à un grade', () => {
    for (const c of CAPACITES_FIXES) {
      expect(gradesAyant([c]).length).toBeGreaterThan(0);
    }
  });

  it('aCapacite suit capacitesDe pour tous les grades', () => {
    const toutes = new Set<Capacite>([
      ...CAPACITES_FIXES,
      ...ZONES_FICHIERS.map((z): Capacite => `fichiers.${z.zone}`),
      'fichiers.ecrire',
    ]);
    for (const role of Object.values(Role)) {
      const siennes = capacitesDe(role);
      for (const c of toutes) {
        expect(aCapacite(role, c)).toBe(siennes.includes(c));
      }
    }
  });

  it('une capacité inconnue est refusée', () => {
    expect(aCapacite(Role.OWNER, 'nimporte.quoi' as Capacite)).toBe(false);
    expect(aCapacite(Role.OWNER, 'fichiers.inconnu')).toBe(false);
  });

  it('chaque grade a un libellé français', () => {
    for (const role of Object.values(Role)) {
      expect(LIBELLES_GRADES[role]).toMatch(/^[A-ZÉ][a-zéè]+( [a-z]+)?$/);
    }
  });

  it('l’ordre des grades contient chaque grade une seule fois', () => {
    expect(tri(ORDRE_GRADES)).toEqual(tri(Object.values(Role)));
  });
});

describe('capacités — un grade de l’équipe n’a que ce que dit la fiche (PANEL_V3 §5)', () => {
  const NOUVEAUX = [
    Role.TESTEUR,
    Role.BUILDER,
    Role.GRAPHISTE,
    Role.SCENARISTE,
    Role.COMMUNITY_MANAGER,
    Role.ANIMATEUR,
    Role.GAME_DESIGNER,
    Role.RESPONSABLE,
  ];

  it.each(NOUVEAUX)(
    '%s : ni IP, ni connexions suspectes, ni grades, ni remise à zéro, ni publication',
    (role) => {
      for (const c of [
        'joueurs.ip',
        'securite.voir',
        'grades.changer',
        'candidatures.reinitialiser',
        'pilotage.demographie',
        'pilotage.revenus',
        'publications.gerer',
        'transferts.gerer',
      ] as const) {
        expect(aCapacite(role, c)).toBe(false);
      }
    },
  );

  it.each(NOUVEAUX.filter((r) => r !== Role.RESPONSABLE))(
    '%s : ni candidatures, ni douane, ni tickets des joueurs, ni sanctions, ni journal',
    (role) => {
      for (const c of [
        'candidatures.relire',
        'douane.organiser',
        'douane.examiner',
        'tickets.traiter',
        'sanctions.poser',
        'prises.forcer',
        'audit.voir',
        'equipe.voir',
      ] as const) {
        expect(aCapacite(role, c)).toBe(false);
      }
    },
  );

  it('fiches joueurs : parmi eux, l’animateur et le responsable seulement', () => {
    expect(NOUVEAUX.filter((r) => aCapacite(r, 'joueurs.voir'))).toEqual([
      Role.ANIMATEUR,
      Role.RESPONSABLE,
    ]);
  });

  it('fichiers : builder en lecture, graphiste en écriture, personne d’autre', () => {
    expect(
      NOUVEAUX.filter((r) =>
        capacitesDe(r).some((c) => c.startsWith('fichiers.')),
      ),
    ).toEqual([Role.BUILDER, Role.GRAPHISTE]);
    expect(aCapacite(Role.BUILDER, 'fichiers.ecrire')).toBe(false);
  });

  it('console : builder, développeur, modérateur et au-dessus', () => {
    expect(gradesAyant(['console.voir', 'console.executer'])).toEqual([
      Role.BUILDER,
      Role.DEVELOPPEUR,
      Role.MODERATOR,
      Role.RESPONSABLE,
      Role.ADMIN,
      Role.OWNER,
    ]);
  });

  it('créatures : poser pour l’animation et la modération, régler pour les grades techniques', () => {
    const PLUS = [Role.RESPONSABLE, Role.ADMIN, Role.OWNER];
    expect(gradesAyant(['creatures.voir'])).toEqual([
      Role.ANIMATEUR,
      Role.GAME_DESIGNER,
      Role.DEVELOPPEUR,
      Role.MODERATOR,
      ...PLUS,
    ]);
    expect(gradesAyant(['creatures.poser'])).toEqual([
      Role.ANIMATEUR,
      Role.MODERATOR,
      ...PLUS,
    ]);
    expect(gradesAyant(['creatures.regler'])).toEqual([
      Role.GAME_DESIGNER,
      Role.DEVELOPPEUR,
      ...PLUS,
    ]);
  });
});

describe('capacités — exigence du 25/10 : rien n’est retiré aux grades techniques', () => {
  it.each([Role.MODELISATEUR, Role.DEVELOPPEUR])(
    '%s garde une capacité par racine de fichiers et l’écriture',
    (role) => {
      const caps = capacitesDe(role);
      for (const racine of SCOPES[role]!) {
        const zone = ZONES_FICHIERS.find((z) => z.chemin === racine.path);
        expect(zone).toBeDefined();
        expect(caps).toContain(`fichiers.${zone!.zone}`);
      }
      expect(caps).toContain('fichiers.ecrire');
    },
  );

  it('le modélisateur garde Nexo, les emotes et les ressources du créateur', () => {
    expect(capacitesDe(Role.MODELISATEUR)).toEqual(
      expect.arrayContaining([
        'fichiers.nexo',
        'fichiers.emotes',
        'fichiers.creator',
      ]),
    );
  });

  it('le développeur garde les tickets « Bug »', () => {
    expect(peutTraiterTicket(Role.DEVELOPPEUR, TicketCategory.BUG)).toBe(true);
  });
});

describe('capacités — incohérences corrigées', () => {
  it('seuls l’administrateur et le propriétaire voient l’IP', () => {
    expect(gradesAyant(['joueurs.ip'])).toEqual([Role.ADMIN, Role.OWNER]);
  });

  it('seuls l’administrateur et le propriétaire remettent une candidature à zéro', () => {
    expect(gradesAyant(['candidatures.reinitialiser'])).toEqual([
      Role.ADMIN,
      Role.OWNER,
    ]);
  });

  it('les grades techniques n’ont ni fiches joueurs ni tickets hors « Bug »', () => {
    for (const role of [Role.MODELISATEUR, Role.DEVELOPPEUR]) {
      expect(aCapacite(role, 'joueurs.voir')).toBe(false);
      expect(aCapacite(role, 'tickets.traiter')).toBe(false);
      for (const cat of Object.values(TicketCategory)) {
        if (cat === TicketCategory.BUG) continue;
        expect(peutTraiterTicket(role, cat)).toBe(false);
      }
    }
    expect(peutTraiterTicket(Role.MODELISATEUR, TicketCategory.BUG)).toBe(
      false,
    );
  });

  it('la modération traite toutes les catégories de tickets', () => {
    for (const role of [
      Role.HELPER,
      Role.WHITELIST_REVIEWER,
      Role.MODERATOR,
      Role.ADMIN,
    ]) {
      for (const cat of Object.values(TicketCategory)) {
        expect(peutTraiterTicket(role, cat)).toBe(true);
      }
    }
  });

  it('Recruteur et Modérateur n’ont aucune zone de fichiers', () => {
    for (const role of [Role.WHITELIST_REVIEWER, Role.MODERATOR, Role.HELPER]) {
      expect(capacitesDe(role).some((c) => c.startsWith('fichiers.'))).toBe(
        false,
      );
    }
  });
});

describe('capacités — message de refus', () => {
  it('dit « administrateurs » pour une capacité de direction', () => {
    expect(messageRefus(['joueurs.ip'])).toBe('Réservé aux administrateurs.');
  });

  it('nomme les grades en français, sans code brut', () => {
    expect(messageRefus(['fichiers.abilities'])).toBe(
      'Réservé à : Développeur, Administrateur, Propriétaire.',
    );
  });

  it('prend l’union des capacités demandées', () => {
    expect(messageRefus(['tickets.traiter', 'tickets.bug'])).toBe(
      'Réservé à : Testeur, Game designer, Helper, Développeur, Recruteur, Modérateur, Responsable, Administrateur, Propriétaire.',
    );
  });

  it('propriétaire seul', () => {
    expect(messageRefus(['pilotage.revenus'])).toBe('Réservé au propriétaire.');
  });
});
