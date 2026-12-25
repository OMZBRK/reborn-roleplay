import { Injectable } from '@nestjs/common';
import { Cron, CronExpression } from '@nestjs/schedule';
import { ConsoleService } from './console.service';

/**
 * Tâche planifiée de la console, à part du service pour qu'il reste testable
 * seul (comme GameTachesService). Toutes les 10 s : une commande restée sans
 * réponse d'un serveur tombé reçoit son issue au journal.
 */
@Injectable()
export class ConsoleTachesService {
  constructor(private readonly console: ConsoleService) {}

  @Cron(CronExpression.EVERY_10_SECONDS)
  toutesLesDixSecondes(): void {
    this.console.balayer();
  }
}
