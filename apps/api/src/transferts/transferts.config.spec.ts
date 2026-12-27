import {
  extension,
  LIMITES,
  nettoyerNom,
  refusContenu,
  refusFichiers,
} from './transferts.config';

const f = (nom: string, taille = 10) => ({ nom, taille });

describe('transferts — noms affichés', () => {
  it.each([
    // « é » écrit en deux caractères, comme sur un Mac.
    ['e\u0301pe\u0301e.bbmodel', 'épée.bbmodel'],
    ['../../etc/passwd.txt', '..-..-etc-passwd.txt'],
    ['C:\\Users\\Lea\\sac.png', 'C:-Users-Lea-sac.png'],
    ['fiche\u202egnp.jar', 'fichegnp.jar'],
    ['a\u0000b\r\nc\u200b.png', 'abc.png'],
    ['  photo.PNG  ', 'photo.PNG'],
  ])('%j → %j', (brut, propre) => {
    expect(nettoyerNom(brut)).toBe(propre);
  });

  it('120 caractères au plus, extension gardée, sans couper un émoji', () => {
    const long = nettoyerNom(`${'a'.repeat(300)}.bbmodel`);
    expect(long).toHaveLength(120);
    expect(long.endsWith('a.bbmodel')).toBe(true);
    expect(nettoyerNom(`${'🍥'.repeat(300)}.png`)).toBe(
      `${'🍥'.repeat(116)}.png`,
    );
  });
});

describe('transferts — types, tailles, nombre', () => {
  it('accepte les types de la liste, quelle que soit la casse', () => {
    for (const e of LIMITES.extensions)
      expect(refusFichiers([f(`a.${e.toUpperCase()}`)])).toBeNull();
  });

  it('les deux écritures d’un même type : jpg et jpeg, yml et yaml', () => {
    for (const nom of ['a.jpg', 'a.jpeg', 'a.yml', 'a.yaml'])
      expect(refusFichiers([f(nom)])).toBeNull();
  });

  it.each(['a.exe', 'a.png.bat', 'a.js', 'a.html', 'a.svg', 'a', '.png', 'a.'])(
    '%s : refusé',
    (nom) => {
      expect(refusFichiers([f(nom)])).toBe(
        `« ${nom} » : ce type de fichier n’est pas accepté.`,
      );
    },
  );

  it('plafonds', () => {
    const { fichierMax } = LIMITES;
    expect(refusFichiers([])).toBe('Ajoute au moins un fichier.');
    expect(refusFichiers(Array(11).fill(f('a.png')))).toBe(
      '10 fichiers au plus par envoi.',
    );
    expect(refusFichiers([f('a.png', 0)])).toBe('« a.png » est vide.');
    expect(refusFichiers([f('a.png', fichierMax)])).toBeNull();
    expect(refusFichiers([f('a.png', fichierMax + 1)])).toBe(
      '« a.png » dépasse 100 Mo.',
    );
    const gros = f('a.zip', fichierMax);
    expect(refusFichiers([gros, gros, gros])).toBeNull();
    expect(refusFichiers([gros, gros, gros, f('b.txt', 1)])).toBe(
      'Un envoi fait 300 Mo au plus.',
    );
  });

  it('extension : la dernière, en minuscules', () => {
    expect(extension('a.png.JAR')).toBe('jar');
  });
});

describe('transferts — contenu', () => {
  const tete = (s: string) => Buffer.from(s, 'latin1');

  it('un programme renommé est refusé', () => {
    for (const debut of ['MZ\x90\x00', '\x7fELF\x02\x01'])
      expect(refusContenu('sac.bbmodel', tete(debut))).toMatch(
        /est un programme/,
      );
  });

  it('png, zip et jar : la signature doit suivre', () => {
    const png = '\x89PNG\r\n\x1a\n';
    const zip = 'PK\x03\x04\x14\x00\x08\x08';
    expect(refusContenu('a.png', tete(png))).toBeNull();
    expect(refusContenu('a.zip', tete(zip))).toBeNull();
    expect(refusContenu('a.jar', tete(zip))).toBeNull();
    expect(refusContenu('a.png', tete(zip))).toBe(
      '« a.png » n’est pas un vrai fichier .png.',
    );
    expect(refusContenu('a.jar', tete(png))).toMatch(/pas un vrai/);
    expect(refusContenu('a.png', tete('\x89PNG'))).toMatch(/pas un vrai/);
  });

  it('un bbmodel compressé, ou court, passe', () => {
    expect(refusContenu('a.bbmodel', tete('<lz>12'))).toBeNull();
    expect(refusContenu('a.txt', tete('M'))).toBeNull();
  });
});
