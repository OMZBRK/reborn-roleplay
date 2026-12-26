import {
  lireDetailCreatures,
  lireEtatCreatures,
  type Apparition,
  type DetailCreatures,
  type Espece,
} from './creatures.lecture';
import {
  bornerChangements,
  changementsMondes,
  changementsPlafonds,
  changementsRegles,
  CHANGEMENTS_MAX,
  resumeApparaitre,
  resumeMondes,
  resumePause,
  resumePlafonds,
  resumeRegles,
  resumeRetirer,
} from './creatures.regles';

const LOUP: Espece = {
  id: 'loup_blanc',
  nom: 'Loup blanc',
  pluriel: 'Loups blancs',
  feminin: false,
  caractere: 'hostile',
  vie: 30,
  degats: 6,
  probleme: null,
};
const SANGLIER: Espece = {
  ...LOUP,
  id: 'sanglier',
  nom: 'Sanglier',
  pluriel: 'Sangliers',
};
const CATALOGUE: DetailCreatures['catalogue'] = {
  especes: [SANGLIER, LOUP],
  groupes: [
    { id: 'forets', nom: 'Forêts' },
    { id: 'neige', nom: 'Neige' },
  ],
  mondes: ['world'],
};
const apparition = (o: Partial<Apparition> = {}): Apparition => ({
  espece: 'sanglier',
  quantite: 1,
  habitat: 'surface',
  groupeMin: 1,
  groupeMax: 3,
  repeuplementMin: 10,
  ...o,
});

describe('résumés', () => {
  it('faire apparaître : singulier, pluriel, joueur, endroit', () => {
    const joueur = { type: 'joueur', uuid: 'u', distance: 12 } as const;
    expect(resumeApparaitre(LOUP, 3, joueur, 'Pseudo')).toBe(
      'Faire apparaître 3 loups blancs près de Pseudo',
    );
    expect(resumeApparaitre(LOUP, 1, joueur, null)).toBe(
      'Faire apparaître 1 loup blanc près d’un joueur',
    );
    const lieu = { type: 'endroit', monde: 'world', x: 120, y: 70, z: -45 };
    expect(resumeApparaitre(SANGLIER, 2, lieu as never, null)).toBe(
      'Faire apparaître 2 sangliers dans world, en 120 70 -45',
    );
    expect(
      resumeApparaitre(SANGLIER, 2, { ...lieu, y: null } as never, null),
    ).toBe('Faire apparaître 2 sangliers dans world, en 120 (sol) -45');
  });

  it('les autres ordres', () => {
    expect(resumeRetirer(null, 'toutes')).toBe('Retirer toutes les créatures');
    expect(resumeRetirer(LOUP, 'staff')).toBe(
      'Retirer les loups blancs posés par le staff',
    );
    expect(resumeRetirer({ ...LOUP, feminin: true }, 'staff')).toContain(
      ' posées par le staff',
    );
    expect(resumeRetirer(null, 'auto')).toBe(
      'Retirer toutes les créatures des apparitions automatiques',
    );
    expect(resumePause(true)).toBe('Mettre les apparitions en pause');
    expect(resumePause(false)).toBe('Relancer les apparitions');
    expect(resumePlafonds({ joueur: 6, serveur: 60 })).toBe(
      'Régler les plafonds : 6 par joueur, 60 sur le serveur',
    );
    expect(resumeMondes(['world'], [])).toBe(
      'Régler les mondes : 1 monde autorisé, 0 zone interdite',
    );
    expect(resumeRegles(2)).toBe('Régler les apparitions : 2 changements');
  });
});

describe('avant / après', () => {
  it('plafonds : seulement ce qui change', () => {
    expect(
      changementsPlafonds(
        { joueur: 6, serveur: 60 },
        { joueur: 8, serveur: 60 },
      ),
    ).toEqual([
      { champ: 'Créatures autour d’un joueur', avant: '6', apres: '8' },
    ]);
  });

  it('mondes et zones : ajoutés, retirés, déplacés', () => {
    const zone = { nom: 'Village', monde: 'world', x1: 0, z1: 0, x2: 9, z2: 9 };
    expect(
      changementsMondes(
        { mondes: ['world', 'nether'], zonesInterdites: [zone] },
        {
          mondes: ['world', 'end'],
          zonesInterdites: [
            { ...zone, x2: 20 },
            { ...zone, nom: 'Port' },
          ],
        },
      ),
    ).toEqual([
      { champ: 'Monde nether', avant: 'autorisé', apres: 'non autorisé' },
      { champ: 'Monde end', avant: 'non autorisé', apres: 'autorisé' },
      {
        champ: 'Zone interdite « Village »',
        avant: 'world, de 0 0 à 9 9',
        apres: 'world, de 0 0 à 20 9',
      },
      {
        champ: 'Zone interdite « Port »',
        avant: 'aucune',
        apres: 'world, de 0 0 à 9 9',
      },
    ]);
  });

  it('apparitions : champ par champ, ajoutées et retirées en une ligne', () => {
    expect(
      changementsRegles(
        [
          { id: 'forets', apparitions: [apparition()] },
          { id: 'neige', apparitions: [apparition({ espece: 'loup_blanc' })] },
        ],
        [
          {
            id: 'forets',
            apparitions: [
              apparition({ quantite: 0.2, groupeMax: 4, repeuplementMin: 15 }),
              apparition({ espece: 'inconnu', habitat: 'souterrain' }),
            ],
          },
        ],
        CATALOGUE,
      ),
    ).toEqual([
      { champ: 'Forêts, Sanglier : quantité', avant: '1', apres: '0,2' },
      {
        champ: 'Forêts, Sanglier : taille d’un groupe',
        avant: '1 à 3',
        apres: '1 à 4',
      },
      {
        champ: 'Forêts, Sanglier : repeuplement',
        avant: '10 min',
        apres: '15 min',
      },
      {
        champ: 'Forêts, inconnu',
        avant: 'absent',
        apres: 'quantité 1, souterrain, groupes de 1 à 3, repeuplement 10 min',
      },
      {
        champ: 'Neige, Loup blanc',
        avant: 'quantité 1, surface, groupes de 1 à 3, repeuplement 10 min',
        apres: 'absent',
      },
    ]);
  });

  it('60 lignes au plus, la dernière dit ce qui manque', () => {
    const lignes = (n: number) =>
      Array.from({ length: n }, (_, i) => ({
        champ: `c${i}`,
        avant: 'a',
        apres: 'b',
      }));
    expect(bornerChangements(lignes(CHANGEMENTS_MAX))).toEqual(
      lignes(CHANGEMENTS_MAX),
    );
    const coupes = bornerChangements(lignes(75));
    expect(coupes).toHaveLength(CHANGEMENTS_MAX);
    expect(coupes.at(-1)).toEqual({
      champ: 'Autres changements',
      avant: '',
      apres: '16 de plus',
    });
  });
});

describe('lecture tolérante', () => {
  it('état : la forme du contrat, quoi qu’envoie le serveur', () => {
    expect(lireEtatCreatures(null)).toBeNull();
    expect(lireEtatCreatures({})).toEqual({
      pause: true,
      versionRegles: 0,
      presentes: { auto: 0, staff: 0 },
      especes: [],
      joueurs: [],
      alerte: null,
    });
    const joueur = { uuid: 'u1', pseudo: 'Pseudo', monde: 'world', autour: 2 };
    expect(
      lireEtatCreatures({
        pause: false,
        versionRegles: 12,
        presentes: { auto: 14, staff: 'x' },
        especes: [{ id: 'sanglier', auto: 10, staff: 0 }, null, { auto: 1 }],
        joueurs: [joueur, 'x', { uuid: 'u2' }],
        alerte: 'Fichier illisible.',
        surprise: 1,
      }),
    ).toEqual({
      pause: false,
      versionRegles: 12,
      presentes: { auto: 14, staff: 0 },
      especes: [{ id: 'sanglier', auto: 10, staff: 0 }],
      joueurs: [joueur],
      alerte: 'Fichier illisible.',
    });
  });

  it('détail : jamais de réglages vides à la place de réglages illisibles', () => {
    expect(lireDetailCreatures(null)).toBeNull();
    expect(lireDetailCreatures({ catalogue: {} })).toBeNull();
    expect(lireDetailCreatures({ regles: { version: 1 } })).toBeNull();
    expect(lireDetailCreatures({ regles: { groupes: [] } })).toBeNull();
    expect(
      lireDetailCreatures({ regles: { version: 1, groupes: [] } }),
    ).toMatchObject({
      regles: { version: 1, mondes: [], zonesInterdites: [], groupes: [] },
      catalogue: { especes: [], groupes: [], mondes: [] },
      limites: { parOrdre: 8, staff: 16 },
    });
  });
});
