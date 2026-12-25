import {
  BadRequestException,
  Logger,
  UnsupportedMediaTypeException,
} from '@nestjs/common';
import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import type { Readable } from 'node:stream';
import type { AuditService } from '../audit/audit.service';
import type { PrismaService } from '../prisma/prisma.service';
import {
  estCleVoix,
  genererCleVoix,
  typeAnnonce,
  typeDeCle,
  typeReel,
  typeServi,
  VOIX_OCTETS_MAX_DEFAUT,
  VOIX_TYPES,
} from './voix.config';
import { WhitelistVoixService } from './whitelist-voix.service';

// Voix en MP4 (AAC) des Mac d'avant macOS 15.4 : acceptée du dépôt à l'écoute.
// Le MP4 sert surtout à la vidéo : tout ce qui n'est pas du son seul est
// refusé. Les fichiers sont bâtis ici, boîte par boîte, sur le modèle de ce que
// Safari écrit : « ftyp » iso5 (isom, iso5, hlsf), « moov », puis des fragments.

const boite = (nom: string, ...contenu: Buffer[]): Buffer => {
  const corps = Buffer.concat(contenu);
  const entete = Buffer.alloc(8);
  entete.writeUInt32BE(8 + corps.length, 0);
  entete.write(nom, 4, 'latin1');
  return Buffer.concat([entete, corps]);
};
const ftyp = (marque: string, ...compatibles: string[]): Buffer =>
  boite(
    'ftyp',
    Buffer.from(marque, 'latin1'),
    Buffer.from([0, 0, 0, 1]),
    Buffer.from(compatibles.join(''), 'latin1'),
  );
const piste = (genre: string): Buffer =>
  boite(
    'trak',
    boite('tkhd', Buffer.alloc(84)),
    boite(
      'mdia',
      boite('mdhd', Buffer.alloc(24)),
      boite(
        'hdlr',
        Buffer.alloc(8),
        Buffer.from(genre, 'latin1'),
        Buffer.alloc(13),
      ),
      boite('minf', Buffer.alloc(40)),
    ),
  );
const moov = (...genres: string[]): Buffer =>
  boite('moov', boite('mvhd', Buffer.alloc(100)), ...genres.map(piste));
const fragment = Buffer.concat([
  boite('moof', Buffer.alloc(80)),
  boite('mdat', Buffer.alloc(2000, 7)),
]);
const SAFARI = Buffer.concat([
  ftyp('iso5', 'isom', 'iso5', 'hlsf'),
  moov('soun'),
  fragment,
  fragment,
]);

describe('voix MP4 — reconnaissance', () => {
  it('type annoncé et clé : audio/mp4, fichier en .m4a', () => {
    expect(typeAnnonce('audio/mp4')).toBe('audio/mp4');
    expect(typeAnnonce('audio/mp4; codecs=mp4a.40.2')).toBe('audio/mp4');
    expect(typeAnnonce('video/mp4')).toBeNull();
    const cle = genererCleVoix('audio/mp4');
    expect(cle.endsWith('.m4a')).toBe(true);
    expect(estCleVoix(cle)).toBe(true);
    expect(typeDeCle(cle)).toBe('audio/mp4');
    expect(estCleVoix(cle.replace('.m4a', '.mp4'))).toBe(false);
    expect(estCleVoix(cle.replace('.m4a', '.html'))).toBe(false);
  });

  it('enregistrement de Safari (iso5, en fragments) reconnu', () => {
    expect(typeReel(SAFARI)).toBe('audio/mp4');
  });

  it.each([
    'M4A ',
    'isom',
    'iso2',
    'iso5',
    'iso6',
    'mp41',
    'mp42',
    'dash',
    'cmfc',
  ])('marque « %s » admise', (marque) => {
    expect(
      typeReel(Buffer.concat([ftyp(marque), moov('soun'), fragment])),
    ).toBe('audio/mp4');
  });

  it('MP4 classique : « moov » après le son, taille du son sur 64 bits', () => {
    const son = Buffer.alloc(16 + 500, 7);
    son.writeUInt32BE(1, 0);
    son.write('mdat', 4, 'latin1');
    son.writeBigUInt64BE(BigInt(son.length), 8);
    expect(typeReel(Buffer.concat([ftyp('mp42'), son, moov('soun')]))).toBe(
      'audio/mp4',
    );
  });

  it('dernière boîte sans taille : elle va jusqu’à la fin du fichier', () => {
    const son = Buffer.alloc(500, 7);
    son.writeUInt32BE(0, 0);
    son.write('mdat', 4, 'latin1');
    expect(typeReel(Buffer.concat([ftyp('iso5'), moov('soun'), son]))).toBe(
      'audio/mp4',
    );
  });

  it.each(['qt  ', 'M4V ', 'heic', 'avif', '3gp4', 'm4a ', '<htm'])(
    'marque « %s » refusée',
    (marque) => {
      // Une marque admise dans les marques compatibles ne suffit pas.
      expect(
        typeReel(Buffer.concat([ftyp(marque, 'isom'), moov('soun'), fragment])),
      ).toBeNull();
    },
  );

  it('vidéo refusée, avec ou sans son, comme toute piste qui n’est pas du son', () => {
    for (const genres of [
      ['vide'],
      ['soun', 'vide'],
      ['vide', 'soun'],
      ['text'],
    ]) {
      expect(
        typeReel(Buffer.concat([ftyp('isom'), moov(...genres), fragment])),
      ).toBeNull();
    }
    // Vidéo cachée dans un second « moov ».
    expect(
      typeReel(Buffer.concat([ftyp('isom'), moov('soun'), moov('vide')])),
    ).toBeNull();
  });

  it('faux MP4 refusés : « ftyp » seul, page web maquillée, fichier coupé', () => {
    const page = Buffer.from('<html><script>alert(1)</script></html>');
    expect(typeReel(ftyp('M4A '))).toBeNull();
    expect(typeReel(Buffer.concat([ftyp('M4A '), page]))).toBeNull();
    expect(typeReel(Buffer.from('<!--ftypM4A --><script>'))).toBeNull();
    expect(typeReel(Buffer.concat([ftyp('M4A '), moov()]))).toBeNull();
    expect(typeReel(Buffer.concat([moov('soun'), ftyp('M4A ')]))).toBeNull();
    // Coupé au milieu de « moov » : illisible.
    expect(typeReel(SAFARI.subarray(0, 120))).toBeNull();
    expect(typeReel(Buffer.alloc(0))).toBeNull();
    expect(typeReel(Buffer.alloc(4096))).toBeNull();
  });

  it('tailles de boîte mensongères : refus, sans boucle ni lecture hors du fichier', () => {
    for (const taille of [1, 2, 7, 0x7fffffff, 0xffffffff]) {
      const faux = Buffer.from(SAFARI);
      faux.writeUInt32BE(taille, 0);
      expect(typeReel(faux)).toBeNull();
    }
  });

  it('plafond : une minute passe à 48 kbit/s comme à 192 kbit/s (repli de Safari)', () => {
    const minute = (bitsParSec: number) => (bitsParSec / 8) * 61 * 1.03;
    expect(minute(48_000)).toBeLessThan(VOIX_OCTETS_MAX_DEFAUT / 3);
    expect(minute(192_000)).toBeLessThan(VOIX_OCTETS_MAX_DEFAUT);
  });
});

describe('voix MP4 — type renvoyé à l’écoute', () => {
  it('toujours un type audio de la liste, jamais un type que le navigateur exécute', () => {
    const cle = genererCleVoix('audio/mp4');
    expect(typeServi('audio/mp4', cle)).toBe('audio/mp4');
    expect(typeServi(null, cle)).toBe('audio/mp4');
    expect(typeServi('text/html', cle)).toBe('audio/mp4');
    expect(typeServi('image/svg+xml', genererCleVoix('audio/ogg'))).toBe(
      'audio/ogg',
    );
    expect(VOIX_TYPES.every((t) => t.startsWith('audio/'))).toBe(true);
  });
});

describe('voix MP4 — dépôt puis écoute', () => {
  let dossier: string;
  const saved = process.env.REBORN_VOICE_DIR;

  beforeEach(() => {
    dossier = mkdtempSync(join(tmpdir(), 'reborn-voix-mp4-'));
    process.env.REBORN_VOICE_DIR = dossier;
    jest.spyOn(Logger.prototype, 'warn').mockImplementation(() => {});
  });

  afterEach(() => {
    jest.restoreAllMocks();
    rmSync(dossier, { recursive: true, force: true });
    if (saved === undefined) delete process.env.REBORN_VOICE_DIR;
    else process.env.REBORN_VOICE_DIR = saved;
  });

  /** Service dont la candidature et le brouillon portent la même voix. */
  const monter = (voix: Record<string, unknown> = {}) => {
    const ligne = { userId: 'u1', voiceDeletedAt: null, ...voix };
    const lire = { findUnique: () => Promise.resolve(ligne) };
    return new WhitelistVoixService(
      {
        whitelistApplication: lire,
        candidatureBrouillon: lire,
      } as unknown as PrismaService,
      { log: () => Promise.resolve() } as unknown as AuditService,
    );
  };
  const lireTout = async (flux: Readable) => {
    const morceaux: Buffer[] = [];
    for await (const m of flux) morceaux.push(m as Buffer);
    return Buffer.concat(morceaux);
  };

  it('contrôlée, rangée en .m4a, puis relue à l’identique en audio/mp4 par le staff et le candidat', async () => {
    const depot = monter();
    const { type, dureeSec } = depot.controler(
      'audio/mp4; codecs=mp4a.40.2',
      '42',
      SAFARI,
    );
    expect([type, dureeSec]).toEqual(['audio/mp4', 42]);
    const cle = await depot.ecrire(SAFARI, type);
    expect(cle.endsWith('.m4a')).toBe(true);
    expect(await depot.existe(cle)).toBe(true);

    const ecoute = monter({ voiceKey: cle, voiceMimeType: type });
    for (const v of [
      await ecoute.ouvrirPourStaff('a1', 's1'),
      await ecoute.ouvrirPourCandidat('u1'),
    ]) {
      expect(v.type).toBe('audio/mp4');
      expect(v.taille).toBe(SAFARI.length);
      expect(Buffer.compare(await lireTout(v.flux), SAFARI)).toBe(0);
    }

    // Type falsifié en base : le navigateur reçoit quand même de l'audio.
    const falsifie = monter({ voiceKey: cle, voiceMimeType: 'text/html' });
    for (const v of [
      await falsifie.ouvrirPourStaff('a1', 's1'),
      await falsifie.ouvrirPourCandidat('u1'),
    ]) {
      expect(v.type).toBe('audio/mp4');
      await lireTout(v.flux);
    }

    expect(await depot.supprimer(cle)).toBe(true);
    expect(await depot.existe(cle)).toBe(false);
  });

  it('refusée : vidéo, type vidéo, ou octets d’un autre format que celui annoncé', () => {
    const service = monter();
    const video = Buffer.concat([
      ftyp('iso5', 'isom'),
      moov('soun', 'vide'),
      fragment,
    ]);
    const webm = Buffer.concat([
      Buffer.from([0x1a, 0x45, 0xdf, 0xa3]),
      Buffer.alloc(4096),
    ]);
    expect(() => service.controler('video/mp4', '42', SAFARI)).toThrow(
      UnsupportedMediaTypeException,
    );
    expect(() => service.controler('audio/mp4', '42', video)).toThrow(
      BadRequestException,
    );
    expect(() => service.controler('audio/mp4', '42', webm)).toThrow(
      BadRequestException,
    );
    expect(() => service.controler('audio/webm', '42', SAFARI)).toThrow(
      BadRequestException,
    );
  });
});
