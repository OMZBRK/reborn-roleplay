import { Injectable, Logger } from '@nestjs/common';
import { Cron, CronExpression } from '@nestjs/schedule';
import { TransfertsService } from './transferts.service';

/**
 * Purge horaire des transferts, à part du service pour qu'il reste testable
 * seul (`@nestjs/schedule` n'est livré qu'en module ESM).
 */
@Injectable()
export class TransfertsTachesService {
  private readonly logger = new Logger(TransfertsTachesService.name);

  constructor(private readonly transferts: TransfertsService) {}

  @Cron(CronExpression.EVERY_HOUR)
  async toutesLesHeures(): Promise<void> {
    try {
      const n = await this.transferts.purger();
      if (n > 0) this.logger.log(`transferts : ${n} envoi(s) effacé(s)`);
    } catch (err) {
      this.logger.warn(`purge des transferts : ${(err as Error).message}`);
    }
  }
}
