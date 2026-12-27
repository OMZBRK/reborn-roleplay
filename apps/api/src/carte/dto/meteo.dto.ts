import { IsIn, IsOptional, ValidateIf } from 'class-validator';
import { Entre, Nom, SiPresent, TexteCourt } from '../../pont/pont.dto';
import { COORDONNEE, NOM_MONDE_MAX } from '../../pont/pont.echange';
import { NOMS_METEO, type TypeMeteo } from '../meteo.lecture';

/**
 * Corps des routes `/v1/admin/meteo/:serveur/*`, avec les bornes et les phrases
 * de ShinobiCore (MeteoPanel.java), qui contrôle tout une seconde fois.
 */

const NUMERO = [1, 2 ** 31 - 1] as const;
const RAYON = [8, 2_000] as const;
const INTENSITE = [1, 100] as const;
/** Une semaine ; au-delà, c'est « sans fin ». */
const DUREE_MIN = [1, 10_080] as const;

const TYPES = Object.keys(NOMS_METEO) as TypeMeteo[];
const parmi = (types: TypeMeteo[]) =>
  IsIn(types, { message: `type : ${types.join(', ')}.` });
/** Une zone n'est jamais « clair ». */
const TypeZone = () => parmi(TYPES.filter((t) => t !== 'clair'));

/** POST …/poser */
export class PoserZoneDto {
  @TexteCourt(NOM_MONDE_MAX)
  monde!: string;

  @Entre(COORDONNEE)
  x!: number;

  @Entre(COORDONNEE)
  z!: number;

  @Entre(RAYON)
  rayon!: number;

  @TypeZone()
  type!: TypeMeteo;

  @Entre(INTENSITE)
  intensite!: number;

  /** Null ou absente : sans fin. */
  @IsOptional()
  @Entre(DUREE_MIN)
  dureeMin?: number | null;

  @Nom()
  nom?: string | null;
}

export class NumeroZoneDto {
  @Entre(NUMERO)
  id!: number;
}

/** POST …/modifier : un champ absent ne change pas. */
export class ModifierZoneDto extends NumeroZoneDto {
  @SiPresent()
  @TexteCourt(NOM_MONDE_MAX)
  monde?: string;

  @SiPresent()
  @Entre(COORDONNEE)
  x?: number;

  @SiPresent()
  @Entre(COORDONNEE)
  z?: number;

  @SiPresent()
  @Entre(RAYON)
  rayon?: number;

  @SiPresent()
  @TypeZone()
  type?: TypeMeteo;

  @SiPresent()
  @Entre(INTENSITE)
  intensite?: number;

  /** Null : sans fin. */
  @IsOptional()
  @Entre(DUREE_MIN)
  dureeMin?: number | null;

  /** Null : enlève le nom. */
  @Nom()
  nom?: string | null;
}

/** POST …/globale */
export class MeteoGlobaleDto {
  @parmi(TYPES)
  type!: TypeMeteo;

  @ValidateIf((o: MeteoGlobaleDto) => o.type !== 'clair')
  @Entre(INTENSITE)
  intensite?: number;

  /** Null ou absente : sans fin. */
  @IsOptional()
  @Entre(DUREE_MIN)
  dureeMin?: number | null;
}

/** POST …/monde */
export class MeteoMondeDto extends MeteoGlobaleDto {
  @TexteCourt(NOM_MONDE_MAX)
  monde!: string;
}
