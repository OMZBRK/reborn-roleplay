import { Body, Controller, Param, Post, UseGuards } from '@nestjs/common';
import { ExigeCapacite } from '../auth/capacite.decorator';
import { CurrentUser } from '../auth/current-user.decorator';
import type { RequestUser } from '../auth/current-user.decorator';
import { JwtAuthGuard } from '../auth/jwt-auth.guard';
import { RolesGuard } from '../auth/roles.guard';
import { PagePontController } from '../pont/pont.page';
import { CreaturesService } from './creatures.service';
import {
  ApparaitreDto,
  MondesDto,
  PauseCreaturesDto,
  PlafondsDto,
  ReglesDto,
  RetirerDto,
} from './dto/creatures.dto';

/**
 * Page « Créatures » du panel (docs/technique/CREATURES.md §5.2). La capacité
 * décide de tout : pas de tri par serveur comme pour la console. Chaque POST
 * exige aussi la double authentification (CreaturesService).
 */
@Controller('admin/creatures')
@UseGuards(JwtAuthGuard, RolesGuard)
@ExigeCapacite('creatures.voir')
export class CreaturesController extends PagePontController {
  constructor(private readonly creatures: CreaturesService) {
    super(creatures);
  }

  /** Ouvert à tous ceux qui voient la page : c'est le bouton d'urgence. */
  @Post(':serveur/pause')
  pause(
    @Param('serveur') serveur: string,
    @Body() dto: PauseCreaturesDto,
    @CurrentUser() user: RequestUser,
  ) {
    return this.creatures.pause(user, serveur, dto);
  }

  @Post(':serveur/apparaitre')
  @ExigeCapacite('creatures.poser')
  apparaitre(
    @Param('serveur') serveur: string,
    @Body() dto: ApparaitreDto,
    @CurrentUser() user: RequestUser,
  ) {
    return this.creatures.apparaitre(user, serveur, dto);
  }

  @Post(':serveur/retirer')
  @ExigeCapacite('creatures.poser')
  retirer(
    @Param('serveur') serveur: string,
    @Body() dto: RetirerDto,
    @CurrentUser() user: RequestUser,
  ) {
    return this.creatures.retirer(user, serveur, dto);
  }

  @Post(':serveur/plafonds')
  @ExigeCapacite('creatures.regler')
  plafonds(
    @Param('serveur') serveur: string,
    @Body() dto: PlafondsDto,
    @CurrentUser() user: RequestUser,
  ) {
    return this.creatures.plafonds(user, serveur, dto);
  }

  @Post(':serveur/mondes')
  @ExigeCapacite('creatures.regler')
  mondes(
    @Param('serveur') serveur: string,
    @Body() dto: MondesDto,
    @CurrentUser() user: RequestUser,
  ) {
    return this.creatures.mondes(user, serveur, dto);
  }

  @Post(':serveur/regles')
  @ExigeCapacite('creatures.regler')
  regles(
    @Param('serveur') serveur: string,
    @Body() dto: ReglesDto,
    @CurrentUser() user: RequestUser,
  ) {
    return this.creatures.regles(user, serveur, dto);
  }
}
