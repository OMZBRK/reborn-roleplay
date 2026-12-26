import { Type } from 'class-transformer';
import {
  Allow,
  ArrayMaxSize,
  IsArray,
  IsBoolean,
  IsIn,
  IsInt,
  IsObject,
  IsOptional,
  IsString,
  IsUUID,
  Max,
  MaxLength,
  Min,
} from 'class-validator';
import { LIGNES_PAR_ENVOI, PROTOCOLE } from '../console.echange';

/**
 * Corps de POST /v1/game/console/echange. L'enveloppe seule est validée ici ;
 * le contenu (état, lignes, issues) est lu champ par champ par
 * console.echange.ts.
 */
export class EchangeConsoleDto {
  @IsIn([PROTOCOLE], {
    message: `protocole : version ${PROTOCOLE} attendue (mets RebornConsole à jour).`,
  })
  protocole!: number;

  /** Identifiant du démarrage du serveur : un autre identifiant = serveur redémarré. */
  @IsUUID('all', { message: 'session : UUID du démarrage attendu.' })
  session!: string;

  @IsObject({ message: 'etat : objet attendu.' })
  etat!: Record<string, unknown>;

  @IsArray({ message: 'lignes : liste attendue.' })
  @ArrayMaxSize(LIGNES_PAR_ENVOI, {
    message: `lignes : ${LIGNES_PAR_ENVOI} au plus par envoi.`,
  })
  @IsObject({ each: true, message: 'lignes : objets attendus.' })
  lignes!: Record<string, unknown>[];

  @IsArray({ message: 'resultats : liste attendue.' })
  @ArrayMaxSize(200, { message: 'resultats : 200 au plus par envoi.' })
  @IsObject({ each: true, message: 'resultats : objets attendus.' })
  resultats!: Record<string, unknown>[];

  /**
   * Modules branchés sur RebornConsole (1.1.0 et plus). Admis tel quel, sans
   * contrôle ici : illisible, il est ignoré et la console continue
   * (pont/pont.echange.ts).
   */
  @Allow()
  pont?: unknown;
}

/** GET /v1/admin/console/:serveur/lignes */
export class LignesConsoleQueryDto {
  /** Dernière ligne reçue par la page ; absente ou 0 = tout le tampon. */
  @IsOptional()
  @Type(() => Number)
  @IsInt()
  @Min(0)
  apres?: number;

  /** Session de cette dernière ligne : si le serveur a redémarré, `apres` ne vaut plus rien. */
  @IsOptional()
  @IsUUID('all')
  session?: string;
}

/** POST /v1/admin/console/:serveur/commandes */
export class EnvoyerCommandeDto {
  @IsString({ message: 'commande : texte attendu.' })
  @MaxLength(1000, { message: 'commande : trop longue.' })
  commande!: string;

  /** Commande sensible : la personne a confirmé. */
  @IsOptional()
  @IsBoolean()
  confirme?: boolean;
}

/** GET /v1/admin/console/:serveur/commandes */
export class HistoriqueConsoleQueryDto {
  @IsOptional()
  @Type(() => Number)
  @IsInt()
  @Min(1)
  @Max(100)
  limite?: number = 50;
}
