import { Type } from 'class-transformer';
import {
  IsArray,
  IsBoolean,
  IsInt,
  IsOptional,
  IsString,
  ValidateNested,
} from 'class-validator';

class FichierDto {
  @IsString()
  nom!: string;

  @IsInt()
  taille!: number;
}

/** La forme seulement : les plafonds et leurs phrases sont dans le service. */
export class CreerTransfertDto {
  @IsOptional()
  @IsString()
  message?: string;

  @IsOptional()
  @IsBoolean()
  equipe?: boolean;

  @IsOptional()
  @IsArray()
  @IsString({ each: true })
  destinataires?: string[];

  @IsArray()
  @ValidateNested({ each: true })
  @Type(() => FichierDto)
  fichiers!: FichierDto[];
}
