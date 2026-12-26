import { Module } from '@nestjs/common';
import { GameModule } from '../game/game.module';
import { JournalServeurs } from './pont.journal';
import { PontService } from './pont.service';

/**
 * Pont entre le panel et les plugins branchés sur RebornConsole
 * (docs/technique/CREATURES.md §4). `ConsoleModule` lui passe sa part de chaque
 * échange ; un module du panel (créatures) lit l'état et envoie des ordres.
 */
@Module({
  imports: [GameModule],
  providers: [PontService, JournalServeurs],
  exports: [PontService, JournalServeurs],
})
export class PontModule {}
