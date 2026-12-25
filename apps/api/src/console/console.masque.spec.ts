import { masquer, masquerCommande } from './console.masque';

describe('masquer', () => {
  it.each([
    [
      'Omar[/192.0.2.17:51234] logged in',
      'Omar[/[ip masquée]:51234] logged in',
    ],
    ['Disconnecting /203.0.113.9.', 'Disconnecting /[ip masquée].'],
    ['[/[2001:db8::1f]:51234]', '[/[[ip masquée]]:51234]'],
    ['depuis 2001:db8::1: refusé', 'depuis [ip masquée]: refusé'],
    [
      'issued server command: /login hunter2',
      'issued server command: /login [masqué]',
    ],
    ['/authme:register a b', '/authme:register [masqué]'],
    [
      'CONSOLE issued server command: /sudo Toto login hunter2',
      'CONSOLE issued server command: /sudo Toto login [masqué]',
    ],
    ['password=hunter2, port=3306', 'password=[masqué], port=3306'],
    ['db-password: "a b c"', 'db-password: [masqué]'],
    ['REBORN_GAME_SECRET = abc', 'REBORN_GAME_SECRET = [masqué]'],
    ['{"token":"abc","x":1}', '{"token":[masqué],"x":1}'],
    ['Authorization: Bearer abcdefgh.ijkl', 'Authorization: Bearer [masqué]'],
    ['Authorization: Basic cmVib3JuOm1kcA==', 'Authorization: Basic [masqué]'],
    ['jeu eyJzdWIiOiIxMjM0.c2lnbmF0dXJlLWxvbmd1ZQ fin', 'jeu [masqué] fin'],
    [
      'https://discord.com/api/webhooks/1/abc-DEF',
      'https://discord.com/api/webhooks/[masqué]',
    ],
    ['mysql://reborn:mdp@base/x', 'mysql://reborn:[masqué]@base/x'],
  ])('%s', (texte, attendu) => {
    expect(masquer(texte)).toBe(attendu);
  });

  it.each([
    '[12:30:45 INFO]: Done (3.214s)!',
    'Purpur 26.3-1234 (MC: 26.3)',
    'Loaded basic settings for world',
    'fabric-api 0.169.0+26.3',
    'net.minecraft.Foo::bar',
    'Omar a trouvé le secret du village',
    'Jeton de jeu refusé : trop vieux',
    'UUID of player Omar is 069a79f4-44e9-4726-a5be-fca90e38aaf5',
  ])('laisse tel quel : %s', (texte) => {
    expect(masquer(texte)).toBe(texte);
  });

  it('une ligne faite pour ralentir le masquage reste rapide', () => {
    const debut = Date.now();
    for (const motif of [
      'secret',
      'a:',
      '1.',
      'eyJa.',
      '-eyJ',
      '"token":"',
      '/login',
      'issued server command: ',
    ]) {
      masquer(motif.repeat(2_000).slice(0, 2_000));
    }
    expect(Date.now() - debut).toBeLessThan(500);
  });

  // Le motif des jetons relisait la suite depuis chaque « -eyJ » : une page de
  // lignes pareilles arrêtait l'API. Longues ici, pour que l'écart se voie.
  it('un texte fait contre le motif des jetons reste rapide', () => {
    const texte = '-eyJ'.repeat(10_000);
    const debut = performance.now();
    for (let i = 0; i < 5; i++) expect(masquer(texte)).toBe(texte);
    expect(performance.now() - debut).toBeLessThan(400);
    expect(masquer('a.eyJzdWIiOiIxMjM0.c2lnbmF0dXJlLWxvbmc')).toBe(
      'a.[masqué]',
    );
  });

  it('commande sans barre oblique : le mot de passe est masqué aussi', () => {
    expect(masquerCommande('login hunter2')).toBe('login [masqué]');
    expect(masquerCommande('ban-ip 192.0.2.17')).toBe('ban-ip [ip masquée]');
    expect(masquerCommande('list')).toBe('list');
    for (const [commande, attendu] of [
      ['sudo Toto login azerty', 'sudo Toto login [masqué]'],
      ['sudo Toto /register a b', 'sudo Toto /register [masqué]'],
      [
        'execute as Toto run authme:Login azerty',
        'execute as Toto run authme:Login [masqué]',
      ],
      ['authme changepassword Toto a', 'authme changepassword [masqué]'],
      ['say le relogin marche', 'say le relogin marche'],
    ]) {
      expect(masquerCommande(commande)).toBe(attendu);
    }
  });
});
