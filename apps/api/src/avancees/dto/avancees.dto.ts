import { IsString } from 'class-validator';

/** La forme seulement : les plafonds et leurs phrases sont dans le service. */
export class TexteDto {
  @IsString()
  texte!: string;
}

export class RealisationDto {
  @IsString()
  titre!: string;

  @IsString()
  envoiId!: string;
}
