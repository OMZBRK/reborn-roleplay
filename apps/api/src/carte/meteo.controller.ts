import { Body, Controller, Param, Post, UseGuards } from '@nestjs/common';
import { ExigeCapacite } from '../auth/capacite.decorator';
import { CurrentUser } from '../auth/current-user.decorator';
import type { RequestUser } from '../auth/current-user.decorator';
import { JwtAuthGuard } from '../auth/jwt-auth.guard';
import { RolesGuard } from '../auth/roles.guard';
import { PagePontController } from '../pont/pont.page';
import {
  MeteoGlobaleDto,
  MeteoMondeDto,
  ModifierZoneDto,
  NumeroZoneDto,
  PoserZoneDto,
} from './dto/meteo.dto';
import { MeteoService } from './meteo.service';

/** Météo, sur la page « Carte » du panel. Un ordre exige aussi la double authentification. */
@Controller('admin/meteo')
@UseGuards(JwtAuthGuard, RolesGuard)
@ExigeCapacite('carte.voir')
export class MeteoController extends PagePontController {
  constructor(private readonly meteo: MeteoService) {
    super(meteo);
  }

  @Post(':serveur/poser')
  @ExigeCapacite('meteo.poser')
  poser(
    @Param('serveur') serveur: string,
    @Body() dto: PoserZoneDto,
    @CurrentUser() user: RequestUser,
  ) {
    return this.meteo.poser(user, serveur, dto);
  }

  @Post(':serveur/modifier')
  @ExigeCapacite('meteo.poser')
  modifier(
    @Param('serveur') serveur: string,
    @Body() dto: ModifierZoneDto,
    @CurrentUser() user: RequestUser,
  ) {
    return this.meteo.modifier(user, serveur, dto);
  }

  @Post(':serveur/retirer')
  @ExigeCapacite('meteo.poser')
  retirer(
    @Param('serveur') serveur: string,
    @Body() dto: NumeroZoneDto,
    @CurrentUser() user: RequestUser,
  ) {
    return this.meteo.retirer(user, serveur, dto);
  }

  @Post(':serveur/globale')
  @ExigeCapacite('meteo.poser')
  globale(
    @Param('serveur') serveur: string,
    @Body() dto: MeteoGlobaleDto,
    @CurrentUser() user: RequestUser,
  ) {
    return this.meteo.globale(user, serveur, dto);
  }

  @Post(':serveur/monde')
  @ExigeCapacite('meteo.poser')
  monde(
    @Param('serveur') serveur: string,
    @Body() dto: MeteoMondeDto,
    @CurrentUser() user: RequestUser,
  ) {
    return this.meteo.monde(user, serveur, dto);
  }
}
