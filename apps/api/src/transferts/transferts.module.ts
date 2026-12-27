import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module';
import { PontModule } from '../pont/pont.module';
import { TransfertsController } from './transferts.controller';
import { TransfertsService } from './transferts.service';
import { TransfertsTachesService } from './transferts-taches.service';

/**
 * Page « Transferts » du panel. `PontModule` prête la file d'écriture du
 * journal ; Prisma et les webhooks sont des modules globaux.
 */
@Module({
  imports: [AuthModule, PontModule],
  controllers: [TransfertsController],
  providers: [TransfertsService, TransfertsTachesService],
  exports: [TransfertsService],
})
export class TransfertsModule {}
