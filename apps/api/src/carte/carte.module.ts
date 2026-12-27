import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module';
import { GameModule } from '../game/game.module';
import { PontModule } from '../pont/pont.module';
import { CarteJeuController } from './carte-jeu.controller';
import { CarteController, TuilesPublicController } from './carte.controller';
import { CarteService } from './carte.service';
import { TuilesService } from './carte.tuiles';
import { LumieresController } from './lumieres.controller';
import { LumieresService } from './lumieres.service';
import { MeteoController } from './meteo.controller';
import { MeteoService } from './meteo.service';

/**
 * Page « Carte » du panel : trois modules du pont, `carte` (RebornConsole),
 * `meteo` et `lumieres` (ShinobiCore), et les images envoyées par le jeu.
 * `GameModule` vérifie et signe leur réception. Prisma est global.
 */
@Module({
  imports: [AuthModule, GameModule, PontModule],
  controllers: [
    CarteJeuController,
    CarteController,
    TuilesPublicController,
    MeteoController,
    LumieresController,
  ],
  providers: [CarteService, TuilesService, MeteoService, LumieresService],
})
export class CarteModule {}
