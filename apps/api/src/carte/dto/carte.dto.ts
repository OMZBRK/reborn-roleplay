import { IsIn, IsString } from 'class-validator';
import { Entre, TexteCourt } from '../../pont/pont.dto';
import { COORDONNEE, NOM_MONDE_MAX } from '../../pont/pont.echange';
import { LIMITES } from '../carte.lecture';

const PROTOCOLE = 1;
/** Bord du monde, en tuiles de 256 blocs. */
const TUILE = [-117_188, 117_187] as const;

/** POST /v1/game/carte/tuiles (Envoi.java, RebornConsole). */
export class TuileDto {
  @IsIn([PROTOCOLE], {
    message: `protocole : version ${PROTOCOLE} attendue (mets RebornConsole à jour).`,
  })
  protocole!: number;

  @TexteCourt(NOM_MONDE_MAX)
  monde!: string;

  @Entre(TUILE)
  tx!: number;

  @Entre(TUILE)
  tz!: number;

  /** En base64 ; TuilesService contrôle l'image. */
  @IsString({ message: 'png : texte attendu.' })
  png!: string;
}

/** POST /v1/admin/carte/:serveur/dessiner */
export class DessinerDto {
  @TexteCourt(NOM_MONDE_MAX)
  monde!: string;

  @Entre(COORDONNEE)
  x!: number;

  @Entre(COORDONNEE)
  z!: number;

  @Entre([LIMITES.rayonMin, LIMITES.rayonMax])
  rayon!: number;
}
