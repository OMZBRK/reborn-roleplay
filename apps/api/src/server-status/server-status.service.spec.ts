import { adresseDuStatut } from './server-status.service';

const lanceur = {
  REBORN_SERVER_HOST: 'principal.test',
  REBORN_SERVER_PORT: '27000',
};

describe('adresseDuStatut', () => {
  it("suit le serveur où l'API envoie les joueurs", () => {
    expect(
      adresseDuStatut({
        ...lanceur,
        REBORN_SERVER_ID: 'dev',
        REBORN_SERVER_ADDRESSES: 'prod=prod.test:25565,dev=dev.test:25606',
      }),
    ).toEqual({ host: 'dev.test', port: 25606 });
  });

  it("garde l'adresse du launcher sans serveur par défaut, ou sans son adresse", () => {
    const attendu = { host: 'principal.test', port: 27000 };
    expect(adresseDuStatut(lanceur)).toEqual(attendu);
    expect(
      adresseDuStatut({
        ...lanceur,
        REBORN_SERVER_ADDRESSES: 'dev=dev.test:25606',
      }),
    ).toEqual(attendu);
    expect(
      adresseDuStatut({
        ...lanceur,
        REBORN_SERVER_ID: 'prod',
        REBORN_SERVER_ADDRESSES: 'dev=dev.test:25606',
      }),
    ).toEqual(attendu);
  });

  it('reprend le port par défaut quand le port est absent ou invalide', () => {
    for (const port of [undefined, '', 'abc', '0', '70000']) {
      expect(
        adresseDuStatut({
          REBORN_SERVER_HOST: 'principal.test',
          REBORN_SERVER_PORT: port,
        }),
      ).toEqual({ host: 'principal.test', port: 25565 });
    }
  });

  it('rend null quand aucune adresse n’est connue', () => {
    expect(adresseDuStatut({})).toBeNull();
    expect(adresseDuStatut({ REBORN_SERVER_ID: 'dev' })).toBeNull();
  });
});
