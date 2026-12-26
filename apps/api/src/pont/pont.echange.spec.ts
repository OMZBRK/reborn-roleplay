import {
  DETAIL_OCTETS_MAX,
  ETAT_OCTETS_MAX,
  lirePont,
  MODULES_MAX,
  RESULTATS_MAX,
} from './pont.echange';

const MODULE = {
  module: 'creatures',
  version: '1.0.0',
  empreinte: '12-1',
  etat: { pause: true },
  detail: { regles: {} },
};
const pont = (o: object = {}) => ({ version: 1, modules: [MODULE], ...o });

describe('lirePont', () => {
  it('lit un pont complet ; état, détail et résultats sont facultatifs', () => {
    expect(
      lirePont(
        pont({ resultats: [{ id: 'a', etat: 'faite', detail: 'Fait.' }] }),
      ),
    ).toEqual({
      modules: [MODULE],
      ageMs: 0,
      resultats: [{ id: 'a', etat: 'faite', detail: 'Fait.' }],
    });
    expect(
      lirePont({ version: 1, modules: [{ module: 'creatures' }] }),
    ).toEqual({
      modules: [
        {
          module: 'creatures',
          version: null,
          empreinte: null,
          etat: null,
          detail: null,
        },
      ],
      ageMs: 0,
      resultats: [],
    });
    expect(lirePont({ version: 1, modules: [] })).toEqual({
      modules: [],
      ageMs: 0,
      resultats: [],
    });
  });

  it('serveur qui démarre : pas de liste, ce n’est ni un pont absent ni un plugin absent', () => {
    expect(
      lirePont({
        version: 1,
        pret: false,
        resultats: [{ id: 'a', etat: 'refusee' }],
      }),
    ).toEqual({
      modules: null,
      ageMs: 0,
      resultats: [{ id: 'a', etat: 'refusee', detail: null }],
    });
    // Le mot « pret » ne suffit pas à rendre lisible un pont sans liste.
    expect(lirePont({ version: 1, pret: true })).toBeNull();
    expect(lirePont(pont({ pret: 'non' }))?.modules).toEqual([MODULE]);
  });

  it('âge du relevé : borné, zéro s’il est illisible', () => {
    const age = (ageMs: unknown) => lirePont(pont({ ageMs }))?.ageMs;
    expect(age(60_400)).toBe(60_400);
    for (const faux of [undefined, null, '12', -5, NaN]) {
      expect(age(faux)).toBe(0);
    }
    expect(age(1e15)).toBe(24 * 3600 * 1000);
  });

  it('illisible, ou d’une autre version : comme absent', () => {
    for (const faux of [
      undefined,
      null,
      'pont',
      12,
      [],
      {},
      pont({ version: 2 }),
      pont({ version: '1' }),
      pont({ modules: {} }),
    ]) {
      expect(lirePont(faux)).toBeNull();
    }
  });

  it('un module illisible est écarté seul, le premier d’un même nom gagne', () => {
    const lu = lirePont(
      pont({
        modules: [
          null,
          'creatures',
          {},
          { module: 'Créatures' },
          { module: 'a' },
          MODULE,
          { ...MODULE, version: '9' },
          { ...MODULE, module: 'meteo', version: 3, etat: 'x', detail: [] },
        ],
      }),
    );
    expect(lu?.modules).toEqual([
      MODULE,
      {
        module: 'meteo',
        version: null,
        empreinte: '12-1',
        etat: null,
        detail: null,
      },
    ]);
  });

  it('bornes : 8 modules, 50 résultats, 16 Ko d’état, 48 Ko de détail en octets', () => {
    const lu = lirePont({
      version: 1,
      modules: Array.from({ length: 20 }, (_, i) => ({
        module: `module_${i}`,
      })),
      resultats: Array.from({ length: 80 }, (_, i) => ({
        id: `r${i}`,
        etat: 'faite',
      })),
    });
    expect(lu?.modules).toHaveLength(MODULES_MAX);
    expect(lu?.resultats).toHaveLength(RESULTATS_MAX);

    // « é » pèse deux octets : c'est bien l'octet qui compte. {"t":""} en prend 8.
    const de = (octets: number) => ({ t: 'é'.repeat((octets - 8) / 2) });
    const juste = lirePont(
      pont({
        modules: [
          {
            ...MODULE,
            etat: de(ETAT_OCTETS_MAX),
            detail: de(DETAIL_OCTETS_MAX),
          },
        ],
      }),
    );
    expect(juste?.modules?.[0].etat).toEqual(expect.any(Object));
    expect(juste?.modules?.[0].detail).toEqual(expect.any(Object));
    const trop = lirePont(
      pont({
        modules: [
          {
            ...MODULE,
            etat: de(ETAT_OCTETS_MAX + 2),
            detail: de(DETAIL_OCTETS_MAX + 2),
          },
        ],
      }),
    );
    expect(trop?.modules?.[0]).toMatchObject({
      module: 'creatures',
      etat: null,
      detail: null,
    });
  });

  it('détail sans empreinte : écarté, l’API ne saurait pas dire qu’elle l’a', () => {
    const lu = lirePont(pont({ modules: [{ ...MODULE, empreinte: '' }] }));
    expect(lu?.modules?.[0]).toMatchObject({ empreinte: null, detail: null });
  });

  it('résultat illisible écarté seul', () => {
    const lu = lirePont(
      pont({
        resultats: [
          null,
          {},
          { id: 'a', etat: 'magie' },
          { id: 'b', etat: 'refusee' },
        ],
      }),
    );
    expect(lu?.resultats.map((r) => r.id)).toContain('b');
    expect(lu?.resultats.map((r) => r.id)).not.toContain('');
  });
});
