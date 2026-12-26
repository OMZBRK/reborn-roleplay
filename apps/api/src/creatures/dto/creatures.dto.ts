import { Type } from 'class-transformer';
import {
  ArrayUnique,
  IsBoolean,
  IsIn,
  IsInt,
  IsObject,
  IsOptional,
  IsString,
  IsUUID,
  Matches,
  Max,
  MaxLength,
  Min,
  ValidateBy,
  ValidateIf,
  ValidateNested,
  type ValidationArguments,
} from 'class-validator';
import {
  APPARITIONS_MAX,
  BORNES,
  francais,
  GROUPES,
  MONDES_MAX,
  MOTIF_ESPECE,
  NOM_MONDE_MAX,
  NOM_ZONE_MAX,
  ORIGINES,
  ZONES_MAX,
  type Origine,
} from '../creatures.regles';
import type { Habitat } from '../creatures.lecture';

/**
 * Corps des routes `/v1/admin/creatures/:serveur/*` : les `donnees` du §4.6 de
 * CREATURES.md. Une seule phrase par champ fautif ; celle d'un champ imbriqué
 * est précédée de son chemin (« lieu.distance : de 6 à 32. »).
 */

/** Nombre entre deux bornes incluses, entier sauf mention. */
const Entre = (
  [min, max]: readonly [number, number],
  { decimal = false } = {},
) =>
  ValidateBy({
    name: 'entre',
    validator: {
      validate: (v: unknown) =>
        typeof v === 'number' &&
        (decimal ? Number.isFinite(v) : Number.isInteger(v)) &&
        v >= min &&
        v <= max,
      defaultMessage: (a?: ValidationArguments) => {
        const v = a?.value as unknown;
        const bornes = `de ${francais(min)} à ${francais(max)}`;
        const entier = typeof v === 'number' && v > min && v < max;
        return `${a?.property} : ${entier ? 'nombre entier, ' : ''}${bornes}.`;
      },
    },
  });

/** Texte sur une ligne, sans caractère invisible, avec autre chose que des espaces. */
const texteCourt = (v: unknown, max: number): v is string =>
  typeof v === 'string' &&
  v.length <= max &&
  v.trim() !== '' &&
  !/[\p{Cc}\p{Cs}]/u.test(v);

const TexteCourt = (max: number) =>
  ValidateBy({
    name: 'texteCourt',
    validator: {
      validate: (v: unknown) => texteCourt(v, max),
      defaultMessage: (a?: ValidationArguments) =>
        `${a?.property} : 1 à ${max} caractères attendus.`,
    },
  });

/** Liste bornée, dont chaque élément passe `estBon`. */
const Liste = (max: number, quoi: string, estBon: (e: unknown) => boolean) =>
  ValidateBy({
    name: 'liste',
    validator: {
      validate: (v: unknown) =>
        Array.isArray(v) && v.length <= max && v.every(estBon),
      defaultMessage: (a?: ValidationArguments) =>
        `${a?.property} : liste de ${max} ${quoi} au plus attendue.`,
    },
  });

const estObjet = (e: unknown) =>
  typeof e === 'object' && e !== null && !Array.isArray(e);

const Espece = (message = 'espece : nom d’une créature attendu.') =>
  Matches(MOTIF_ESPECE, { message });

/** Version des réglages que la page affichait. */
const VersionBase = () =>
  ValidateBy({
    name: 'versionBase',
    validator: {
      validate: (v: unknown) => Number.isSafeInteger(v) && (v as number) >= 0,
      defaultMessage: () => 'versionBase : version des réglages attendue.',
    },
  });

/** GET /v1/admin/creatures/:serveur */
export class VoirCreaturesQueryDto {
  /** Détail que la page a déjà : il n'est pas renvoyé. */
  @IsOptional()
  @IsString()
  @MaxLength(64)
  empreinte?: string;
}

/** GET /v1/admin/creatures/:serveur/ordres */
export class OrdresCreaturesQueryDto {
  @IsOptional()
  @Type(() => Number)
  @IsInt()
  @Min(1)
  @Max(100)
  limite?: number = 20;
}

/** POST …/pause */
export class PauseCreaturesDto {
  @IsBoolean({ message: 'pause : vrai ou faux attendu.' })
  pause!: boolean;
}

const pres = (o: LieuDto) => o.type === 'joueur';
const endroit = (o: LieuDto) => o.type === 'endroit';

export class LieuDto {
  @IsIn(['joueur', 'endroit'], {
    message: 'type : « joueur » ou « endroit » attendu.',
  })
  type!: 'joueur' | 'endroit';

  @ValidateIf(pres)
  @IsUUID('all', { message: 'uuid : joueur attendu.' })
  uuid?: string;

  /** Blocs entre le joueur et les créatures. */
  @ValidateIf(pres)
  @IsOptional()
  @Entre(BORNES.distance)
  distance?: number;

  @ValidateIf(endroit)
  @TexteCourt(NOM_MONDE_MAX)
  monde?: string;

  @ValidateIf(endroit)
  @Entre(BORNES.coordonnee)
  x?: number;

  /** Null ou absent : le sol le plus haut à cet endroit. */
  @ValidateIf(endroit)
  @IsOptional()
  @Entre(BORNES.hauteur)
  y?: number | null;

  @ValidateIf(endroit)
  @Entre(BORNES.coordonnee)
  z?: number;
}

/** POST …/apparaitre */
export class ApparaitreDto {
  @Espece()
  espece!: string;

  @Entre(BORNES.nombre)
  nombre!: number;

  /** Absente : la durée réglée sur le serveur (30 minutes). */
  @IsOptional()
  @Entre(BORNES.dureeMin)
  dureeMin?: number;

  @IsObject({ message: 'lieu : joueur ou endroit attendu.' })
  @ValidateNested()
  @Type(() => LieuDto)
  lieu!: LieuDto;
}

/** POST …/retirer */
export class RetirerDto {
  /** Null, écrit en toutes lettres : toutes les créatures. */
  @ValidateIf((o: RetirerDto) => o.espece !== null)
  @Espece(
    'espece : nom d’une créature attendu, ou null pour les retirer toutes.',
  )
  espece!: string | null;

  @IsIn(ORIGINES, {
    message: 'origine : « toutes », « auto » ou « staff » attendu.',
  })
  origine!: Origine;

  /** Tout retirer : la personne a confirmé. */
  @IsOptional()
  @IsBoolean({ message: 'confirme : vrai ou faux attendu.' })
  confirme?: boolean;
}

/** POST …/plafonds */
export class PlafondsDto {
  @VersionBase()
  versionBase!: number;

  @Entre(BORNES.parJoueur)
  joueur!: number;

  @Entre(BORNES.parServeur)
  serveur!: number;
}

export class ZoneDto {
  @TexteCourt(NOM_ZONE_MAX)
  nom!: string;

  @TexteCourt(NOM_MONDE_MAX)
  monde!: string;

  @Entre(BORNES.coordonnee)
  x1!: number;

  @Entre(BORNES.coordonnee)
  z1!: number;

  @Entre(BORNES.coordonnee)
  x2!: number;

  @Entre(BORNES.coordonnee)
  z2!: number;
}

/** POST …/mondes : les deux listes entières. */
export class MondesDto {
  @VersionBase()
  versionBase!: number;

  @Liste(MONDES_MAX, 'mondes', (m) => texteCourt(m, NOM_MONDE_MAX))
  @ArrayUnique({ message: 'mondes : le même monde est écrit deux fois.' })
  mondes!: string[];

  @Liste(ZONES_MAX, 'zones', estObjet)
  @ValidateNested({ each: true })
  @Type(() => ZoneDto)
  zonesInterdites!: ZoneDto[];
}

export class ApparitionDto {
  @Espece()
  espece!: string;

  @Entre(BORNES.quantite, { decimal: true })
  quantite!: number;

  @IsIn(['surface', 'souterrain'], {
    message: 'habitat : « surface » ou « souterrain » attendu.',
  })
  habitat!: Habitat;

  @Entre(BORNES.groupe)
  groupeMin!: number;

  @Entre(BORNES.groupe)
  @ValidateBy({
    name: 'auMoinsLeMin',
    validator: {
      validate: (v: unknown, a?: ValidationArguments) =>
        !((v as number) < (a?.object as ApparitionDto).groupeMin),
      defaultMessage: () =>
        'groupeMax : au moins le plus petit nombre du groupe.',
    },
  })
  groupeMax!: number;

  @Entre(BORNES.repeuplementMin)
  repeuplementMin!: number;
}

export class GroupeDto {
  @IsIn(GROUPES, { message: 'id : groupe de biomes inconnu.' })
  id!: string;

  @Liste(APPARITIONS_MAX, 'créatures', estObjet)
  @ArrayUnique((a: ApparitionDto) => a?.espece, {
    message: 'apparitions : la même créature est écrite deux fois.',
  })
  @ValidateNested({ each: true })
  @Type(() => ApparitionDto)
  apparitions!: ApparitionDto[];
}

/** POST …/regles : la liste entière. */
export class ReglesDto {
  @VersionBase()
  versionBase!: number;

  @Liste(GROUPES.length, 'groupes de biomes', estObjet)
  @ArrayUnique((g: GroupeDto) => g?.id, {
    message: 'groupes : le même groupe est écrit deux fois.',
  })
  @ValidateNested({ each: true })
  @Type(() => GroupeDto)
  groupes!: GroupeDto[];
}
