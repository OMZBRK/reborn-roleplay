import {
  Body,
  Controller,
  Get,
  NotFoundException,
  Param,
  Post,
  Query,
  Res,
  UseGuards,
} from '@nestjs/common';
import type { Response } from 'express';
import { ExigeCapacite } from '../auth/capacite.decorator';
import { CurrentUser } from '../auth/current-user.decorator';
import type { RequestUser } from '../auth/current-user.decorator';
import { JwtAuthGuard } from '../auth/jwt-auth.guard';
import { RolesGuard } from '../auth/roles.guard';
import { PagePontController } from '../pont/pont.page';
import { CarteService } from './carte.service';
import { TuilesService } from './carte.tuiles';
import { DessinerDto } from './dto/carte.dto';

/** Page « Carte » du panel : le monde vu du ciel. Un ordre exige aussi la double authentification. */
@Controller('admin/carte')
@UseGuards(JwtAuthGuard, RolesGuard)
@ExigeCapacite('carte.voir')
export class CarteController extends PagePontController {
  constructor(private readonly carte: CarteService) {
    super(carte);
  }

  @Post(':serveur/dessiner')
  @ExigeCapacite('carte.dessiner')
  dessiner(
    @Param('serveur') serveur: string,
    @Body() dto: DessinerDto,
    @CurrentUser() user: RequestUser,
  ) {
    return this.carte.dessiner(user, serveur, dto);
  }

  @Post(':serveur/arreter')
  @ExigeCapacite('carte.dessiner')
  arreter(@Param('serveur') serveur: string, @CurrentUser() user: RequestUser) {
    return this.carte.arreter(user, serveur);
  }
}

/** Lecture d'une tuile par adresse signée : une balise <img> n'envoie pas de jeton. */
@Controller('admin/carte/:serveur/tuiles')
export class TuilesPublicController {
  constructor(private readonly tuiles: TuilesService) {}

  @Get(':empreinte/:fichier')
  lire(
    @Param('serveur') serveur: string,
    @Param('empreinte') empreinte: string,
    @Param('fichier') fichier: string,
    @Query('exp') exp: string,
    @Query('sig') sig: string,
    @Res() res: Response,
  ) {
    const chemin = this.tuiles.chemin(
      serveur,
      empreinte,
      fichier,
      Number(exp),
      String(sig),
    );
    if (!chemin) throw new NotFoundException();
    res.sendFile(
      chemin,
      {
        // « .cartes » commence par un point : sans « allow », Express répond 404.
        dotfiles: 'allow',
        headers: {
          // L'adresse change avec l'image (« v »).
          'Cache-Control': 'private, max-age=31536000, immutable',
          'X-Content-Type-Options': 'nosniff',
        },
      },
      (err) => {
        if (err && !res.headersSent) res.status(404).end();
      },
    );
  }
}
