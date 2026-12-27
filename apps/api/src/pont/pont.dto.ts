import { applyDecorators } from '@nestjs/common';
import { Type } from 'class-transformer';
import {
  IsInt,
  IsOptional,
  IsString,
  Max,
  MaxLength,
  Min,
  ValidateBy,
  ValidateIf,
  type ValidationArguments,
} from 'class-validator';

/**
 * Contrôles communs aux ordres du pont (créatures, carte, météo, lumières). Une
 * seule phrase par champ fautif, qui le nomme.
 */

/** « 0,2 » : comme la page l'écrit. */
export const francais = (v: string | number) =>
  typeof v === 'number' ? String(v).replace('.', ',') : v;

/** Nombre entre deux bornes incluses, entier sauf mention. */
export const Entre = (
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
export const texteCourt = (v: unknown, max: number): v is string =>
  typeof v === 'string' &&
  v.length <= max &&
  v.trim() !== '' &&
  !/[\p{Cc}\p{Cs}]/u.test(v);

export const TexteCourt = (max: number) =>
  ValidateBy({
    name: 'texteCourt',
    validator: {
      validate: (v: unknown) => texteCourt(v, max),
      defaultMessage: (a?: ValidationArguments) =>
        `${a?.property} : 1 à ${max} caractères attendus.`,
    },
  });

/** Ceux que le jeu sait écrire dans le tchat (Champs.java, ShinobiCore) : ni emoji ni §. */
const NOM = /^[ -~\u00a1-\u00a6\u00a8-\u024f’]{0,32}$/;

/** Nom donné par le staff à une zone ou à une lumière ; vide, null ou absent : sans nom. */
export const Nom = () =>
  applyDecorators(
    IsOptional(),
    ValidateBy({
      name: 'nom',
      validator: {
        validate: (v: unknown) => typeof v === 'string' && NOM.test(v.trim()),
        defaultMessage: () =>
          'nom : 32 caractères au plus : lettres latines, chiffres, ponctuation.',
      },
    }),
  );

/** Champ d'une modification : absent, il ne change pas. Null reste refusé. */
export const SiPresent = () => ValidateIf((_o, v) => v !== undefined);

/** GET /v1/admin/<module>/:serveur */
export class VoirModuleQueryDto {
  /** Détail que la page a déjà : il n'est pas renvoyé. */
  @IsOptional()
  @IsString()
  @MaxLength(64)
  empreinte?: string;
}

/** GET /v1/admin/<module>/:serveur/ordres */
export class OrdresModuleQueryDto {
  @IsOptional()
  @Type(() => Number)
  @IsInt()
  @Min(1)
  @Max(100)
  limite?: number = 20;
}
