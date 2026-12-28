import {
  applyDecorators,
  Body,
  Controller,
  Delete,
  Get,
  Post,
  Query,
  Req,
  UseGuards,
} from '@nestjs/common';
import type { Request } from 'express';
import { ExigeCapacite } from '../auth/capacite.decorator';
import type { Capacite } from '../auth/capacites';
import { CurrentUser } from '../auth/current-user.decorator';
import type { RequestUser } from '../auth/current-user.decorator';
import { JwtAuthGuard } from '../auth/jwt-auth.guard';
import { RolesGuard } from '../auth/roles.guard';
import {
  CreateAnimatedItemDto,
  DeleteFileDto,
  ListDirDto,
  MkdirDto,
  MoveDto,
  ReadFileDto,
  ReloadDto,
  UploadFileDto,
  WriteFileDto,
} from './dto/files.dto';
import { FilesDoubleAuthGuard } from './files-double-auth.guard';
import { LIMITES } from './files.envoi';
import { FilesService } from './files.service';
import { ZONES_FICHIERS } from './files.scopes';

/** N'importe quelle zone de fichiers : la garde laisse passer, la carte tranche. */
const UNE_ZONE_FICHIERS: Capacite[] = ZONES_FICHIERS.map(
  (z): Capacite => `fichiers.${z.zone}`,
);

/**
 * Tout ce qui modifie ou recharge : le droit d'écrire, et une session ouverte
 * avec le code à six chiffres, comme pour envoyer une commande en console.
 */
const Modifie = () =>
  applyDecorators(
    ExigeCapacite('fichiers.ecrire'),
    UseGuards(FilesDoubleAuthGuard),
  );

/**
 * `/v1/files/*` — Gestionnaire de fichiers du serveur de DEV (Phase 1).
 *
 * Garde : au moins une capacité `fichiers.<zone>` (builder, graphiste,
 * modélisateur, développeur, admin, owner), et `fichiers.ecrire` pour tout ce
 * qui modifie ou recharge (le builder lit seulement), en plus de la double
 * authentification de la session. Recruteur et Modérateur passaient
 * l'ancienne garde de rang sans rien voir ; ils sont refusés dès la garde.
 * L'accès réel (racines autorisées, écriture racine par racine) reste déterminé
 * PAR GRADE dans la carte de files.scopes.ts — un modélisateur ne voit que Nexo,
 * emotes et creator-assets, un dev en plus MythicMobs/ModelEngine/abilities.
 * Chaque lecture/écriture/suppression est journalisée dans l'AuditLog.
 */
@Controller('files')
@UseGuards(JwtAuthGuard, RolesGuard)
@ExigeCapacite(...UNE_ZONE_FICHIERS)
export class FilesController {
  constructor(private readonly files: FilesService) {}

  /**
   * Racines autorisées + droit d'écriture du grade appelant. Ouvert à tout le
   * staff (réponse vide sans zone) : le panel s'en sert pour savoir quoi
   * afficher, comme avant. `raison` : ce qui manque à cette session pour écrire
   * (même sens que `GET /v1/admin/console`), null si rien ou si le grade n'écrit pas.
   * `fichierMax` : taille contrôlée par la page avant d'envoyer, puis par l'API.
   */
  @Get('scopes')
  @ExigeCapacite('panel.acceder')
  async scopes(@CurrentUser() user: RequestUser) {
    const scopes = this.files.scopesFor(user.role);
    return {
      ...scopes,
      fichierMax: LIMITES.fichier,
      raison: scopes.canWrite ? await this.files.manqueDoubleAuth(user) : null,
    };
  }

  /** Cibles de rechargement (plugins) accessibles au grade appelant (vide sans zone). */
  @Get('reload-targets')
  @ExigeCapacite('panel.acceder')
  reloadTargets(@CurrentUser() user: RequestUser) {
    return this.files.reloadTargetsFor(user.role);
  }

  @Get('list')
  list(@Query() q: ListDirDto, @CurrentUser() user: RequestUser) {
    return this.files.list(user.role, q.path);
  }

  @Get('read')
  read(@Query() q: ReadFileDto, @CurrentUser() user: RequestUser) {
    return this.files.read(user.role, user.sub, q.path);
  }

  @Post('write')
  @Modifie()
  write(@Body() dto: WriteFileDto, @CurrentUser() user: RequestUser) {
    return this.files.write(user.role, user.sub, dto.path, dto.content);
  }

  /** Le fichier est le corps de la requête : rien n'en est lu avant les contrôles. */
  @Post('upload')
  @Modifie()
  upload(
    @Query() q: UploadFileDto,
    @Req() req: Request,
    @CurrentUser() user: RequestUser,
  ) {
    return this.files.upload(user.role, user.sub, q.path, req);
  }

  @Delete()
  @Modifie()
  remove(@Query() q: DeleteFileDto, @CurrentUser() user: RequestUser) {
    return this.files.remove(user.role, user.sub, q.path);
  }

  @Post('mkdir')
  @Modifie()
  mkdir(@Body() dto: MkdirDto, @CurrentUser() user: RequestUser) {
    return this.files.mkdir(user.role, user.sub, dto.path);
  }

  @Post('move')
  @Modifie()
  move(@Body() dto: MoveDto, @CurrentUser() user: RequestUser) {
    return this.files.move(user.role, user.sub, dto.from, dto.to);
  }

  @Post('reload')
  @Modifie()
  reload(@Body() dto: ReloadDto, @CurrentUser() user: RequestUser) {
    return this.files.reload(user.role, user.sub, dto.target);
  }

  /**
   * Générateur « item animé Nexo » — une spritesheet PNG (corps de la requête) →
   * modèle + animation + entrée Nexo écrits d'un coup, puis `nexo reload`.
   * Renvoie l'identifiant `nexo:<id>`.
   */
  @Post('nexo/animated-item')
  @Modifie()
  createAnimatedItem(
    @Query() q: CreateAnimatedItemDto,
    @Req() req: Request,
    @CurrentUser() user: RequestUser,
  ) {
    return this.files.createAnimatedItem(user.role, user.sub, q, req);
  }
}
