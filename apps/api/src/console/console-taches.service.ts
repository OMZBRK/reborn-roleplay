import { Injectable } from '@nestjs/common';
import { Cron, CronExpression } from '@nestjs/schedule';
import { PontService } from '../pont/pont.service';
import { ConsoleService } from './console.service';

/**
 * Tâche planifiée de la console, à part du service pour qu'il reste testable
 * seul (comme GameTachesService). Toutes les 10 s : une commande, ou un ordre du
 * pont, resté sans réponse d'un serveur tombé reçoit son issue au journal.
 */
@Injectable()
export class ConsoleTachesService {
  constructor(
    private readonly console: ConsoleService,
    private readonly pont: PontService,
  ) {}

  @Cron(CronExpression.EVERY_10_SECONDS)
  toutesLesDixSecondes(): void {
    this.console.balayer();
    this.pont.balayer();
  }
}
