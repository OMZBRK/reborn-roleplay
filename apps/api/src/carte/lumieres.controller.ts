import { Body, Controller, Param, Post, UseGuards } from '@nestjs/common';
import { ExigeCapacite } from '../auth/capacite.decorator';
import { CurrentUser } from '../auth/current-user.decorator';
import type { RequestUser } from '../auth/current-user.decorator';
import { JwtAuthGuard } from '../auth/jwt-auth.guard';
import { RolesGuard } from '../auth/roles.guard';
import { PagePontController } from '../pont/pont.page';
import {
  AllumerDto,
  ModifierLumiereDto,
  NumerosLumieresDto,
  PoserLumiereDto,
} from './dto/lumieres.dto';
import { LumieresService } from './lumieres.service';

/** Lumières, sur la page « Carte » du panel. Un ordre exige aussi la double authentification. */
@Controller('admin/lumieres')
@UseGuards(JwtAuthGuard, RolesGuard)
@ExigeCapacite('carte.voir')
export class LumieresController extends PagePontController {
  constructor(private readonly lumieres: LumieresService) {
    super(lumieres);
  }

  @Post(':serveur/poser')
  @ExigeCapacite('lumieres.poser')
  poser(
    @Param('serveur') serveur: string,
    @Body() dto: PoserLumiereDto,
    @CurrentUser() user: RequestUser,
  ) {
    return this.lumieres.poser(user, serveur, dto);
  }

  @Post(':serveur/modifier')
  @ExigeCapacite('lumieres.poser')
  modifier(
    @Param('serveur') serveur: string,
    @Body() dto: ModifierLumiereDto,
    @CurrentUser() user: RequestUser,
  ) {
    return this.lumieres.modifier(user, serveur, dto);
  }

  @Post(':serveur/allumer')
  @ExigeCapacite('lumieres.poser')
  allumer(
    @Param('serveur') serveur: string,
    @Body() dto: AllumerDto,
    @CurrentUser() user: RequestUser,
  ) {
    return this.lumieres.allumer(user, serveur, dto);
  }

  @Post(':serveur/retirer')
  @ExigeCapacite('lumieres.poser')
  retirer(
    @Param('serveur') serveur: string,
    @Body() dto: NumerosLumieresDto,
    @CurrentUser() user: RequestUser,
  ) {
    return this.lumieres.retirer(user, serveur, dto);
  }

  @Post(':serveur/verifier')
  @ExigeCapacite('lumieres.poser')
  verifier(
    @Param('serveur') serveur: string,
    @CurrentUser() user: RequestUser,
  ) {
    return this.lumieres.verifier(user, serveur);
  }
}
