import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module';
import { GameModule } from '../game/game.module';
import { PontModule } from '../pont/pont.module';
import { ConsoleJeuController } from './console-jeu.controller';
import { ConsolePanelController } from './console-panel.controller';
import { ConsoleTachesService } from './console-taches.service';
import { ConsoleService } from './console.service';

/**
 * Console des serveurs de jeu (PANEL_V3 §6, docs/technique/CONSOLE_SERVEUR.md).
 * `GameModule` fournit la vérification et la signature des échanges ;
 * `AuthModule`, les gardes du panel ; `PontModule`, la part des autres plugins
 * dans l'échange, et la file du journal. Prisma et l'audit sont globaux.
 */
@Module({
  imports: [AuthModule, GameModule, PontModule],
  controllers: [ConsoleJeuController, ConsolePanelController],
  providers: [ConsoleService, ConsoleTachesService],
})
export class ConsoleModule {}
