import {
  Body,
  Controller,
  Delete,
  Get,
  NotFoundException,
  Param,
  Patch,
  Post,
  Query,
  Res,
  UploadedFile,
  UseGuards,
  UseInterceptors,
} from '@nestjs/common';
import { FileInterceptor } from '@nestjs/platform-express';
import type { Response } from 'express';
import { ExigeCapacite } from '../auth/capacite.decorator';
import { CurrentUser } from '../auth/current-user.decorator';
import type { RequestUser } from '../auth/current-user.decorator';
import { JwtAuthGuard } from '../auth/jwt-auth.guard';
import { RolesGuard } from '../auth/roles.guard';
import { verifyStaffMediaSignature } from '../staff-messages/staff-media.config';
import type { UploadedImageFile } from '../upload/upload.service';
import { LIMITES } from './avancees.config';
import { AvanceesService } from './avancees.service';
import { RealisationDto, TexteDto } from './dto/avancees.dto';

/**
 * Page « Avancées » du panel : sur quoi chacun travaille, et ce qu'il a fait.
 * On n'écrit que chez soi : le compte vient toujours du jeton.
 */
@Controller('admin/avancees')
@UseGuards(JwtAuthGuard, RolesGuard)
@ExigeCapacite('panel.acceder')
export class AvanceesController {
  constructor(private readonly avancees: AvanceesService) {}

  @Get()
  lister(@CurrentUser() user: RequestUser) {
    return this.avancees.lister(user);
  }

  @Get('membres/:id/realisations')
  realisations(@Param('id') id: string) {
    return this.avancees.realisations(id);
  }

  @Patch('moi')
  ecrire(@Body() { texte }: TexteDto, @CurrentUser() user: RequestUser) {
    return this.avancees.ecrire(user, texte);
  }

  @Post('moi/realisations')
  @UseInterceptors(
    // Au-delà du plafond, c'est le service qui refuse, avec une phrase.
    FileInterceptor('miniature', {
      limits: { fileSize: 5 * LIMITES.miniatureMax },
    }),
  )
  joindre(
    @Body() dto: RealisationDto,
    @CurrentUser() user: RequestUser,
    @UploadedFile() miniature?: UploadedImageFile,
  ) {
    return this.avancees.joindre(user, dto, miniature?.buffer);
  }

  @Delete('realisations/:id')
  retirer(@Param('id') id: string, @CurrentUser() user: RequestUser) {
    return this.avancees.retirer(user, id);
  }
}

/** Lecture d'une miniature par URL signée : une balise <img> n'envoie pas de jeton. */
@Controller('admin/avancees/miniatures')
export class MiniaturesPublicController {
  constructor(private readonly avancees: AvanceesService) {}

  @Get(':id')
  lire(
    @Param('id') id: string,
    @Query('exp') exp: string,
    @Query('sig') sig: string,
    @Res() res: Response,
  ) {
    // Contrôle aussi la forme du nom : jamais un chemin.
    if (!verifyStaffMediaSignature(id, Number(exp), String(sig)))
      throw new NotFoundException();
    res.sendFile(
      this.avancees.chemin(id),
      {
        // « .avancees » commence par un point : sans « allow », Express répond 404.
        dotfiles: 'allow',
        headers: {
          'Cache-Control': 'private, max-age=3600',
          'X-Content-Type-Options': 'nosniff',
        },
      },
      (err) => {
        if (err && !res.headersSent) res.status(404).end();
      },
    );
  }
}
