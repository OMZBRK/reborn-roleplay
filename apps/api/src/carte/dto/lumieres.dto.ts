import { Type } from 'class-transformer';
import {
  IsBoolean,
  IsIn,
  IsObject,
  IsOptional,
  IsUUID,
  ValidateBy,
  ValidateIf,
  ValidateNested,
} from 'class-validator';
import { Entre, Nom, SiPresent, TexteCourt } from '../../pont/pont.dto';
import { COORDONNEE, NOM_MONDE_MAX } from '../../pont/pont.echange';

/**
 * Corps des routes `/v1/admin/lumieres/:serveur/*`, avec les bornes et les
 * phrases de ShinobiCore (LumieresPanel.java), qui contrôle tout une seconde fois.
 */

const NUMERO = [1, 2 ** 31 - 1] as const;
const NIVEAU = [1, 15] as const;
/** Autant qu'un serveur en garde. */
const NUMEROS_MAX = 200;

const Numeros = () =>
  ValidateBy({
    name: 'numeros',
    validator: {
      validate: (v: unknown) =>
        Array.isArray(v) &&
        v.length >= 1 &&
        v.length <= NUMEROS_MAX &&
        v.every((n) => Number.isInteger(n) && n >= 1 && n <= NUMERO[1]),
      defaultMessage: () => `ids : de 1 à ${NUMEROS_MAX} numéros.`,
    },
  });

const pres = (o: LieuLumiereDto) => o.type === 'joueur';
const endroit = (o: LieuLumiereDto) => o.type === 'endroit';

export class LieuLumiereDto {
  @IsIn(['joueur', 'endroit'], {
    message: 'type : « joueur » ou « endroit » attendu.',
  })
  type!: 'joueur' | 'endroit';

  @ValidateIf(pres)
  @IsUUID('all', { message: 'uuid : joueur attendu.' })
  uuid?: string;

  @ValidateIf(endroit)
  @TexteCourt(NOM_MONDE_MAX)
  monde?: string;

  @ValidateIf(endroit)
  @Entre(COORDONNEE)
  x?: number;

  @ValidateIf(endroit)
  @Entre(COORDONNEE)
  z?: number;

  /** Hauteur exacte ; null ou absente : au-dessus du sol le plus haut. */
  @ValidateIf(endroit)
  @IsOptional()
  @Entre([-2_048, 2_048])
  y?: number | null;

  /** Blocs au-dessus du sol, 3 par défaut. */
  @ValidateIf(endroit)
  @IsOptional()
  @Entre([1, 32])
  hauteur?: number | null;
}

/** POST …/poser */
export class PoserLumiereDto {
  @IsObject({ message: 'lieu : joueur ou endroit attendu.' })
  @ValidateNested()
  @Type(() => LieuLumiereDto)
  lieu!: LieuLumiereDto;

  @Entre(NIVEAU)
  niveau!: number;

  @Nom()
  nom?: string | null;
}

/** POST …/modifier : un champ absent ne change pas. */
export class ModifierLumiereDto {
  @Entre(NUMERO)
  id!: number;

  @SiPresent()
  @Entre(NIVEAU)
  niveau?: number;

  /** Null : enlève le nom. */
  @Nom()
  nom?: string | null;
}

/** POST …/retirer */
export class NumerosLumieresDto {
  @Numeros()
  ids!: number[];
}

/** POST …/allumer */
export class AllumerDto extends NumerosLumieresDto {
  @IsBoolean({ message: 'allumee : vrai ou faux attendu.' })
  allumee!: boolean;
}
