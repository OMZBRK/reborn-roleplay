import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module';
import { PontModule } from '../pont/pont.module';
import { TransfertsModule } from '../transferts/transferts.module';
import {
  AvanceesController,
  MiniaturesPublicController,
} from './avancees.controller';
import { AvanceesService } from './avancees.service';

/**
 * Page « Avancées » du panel. `TransfertsModule` prête le retrait d'un envoi,
 * `PontModule` la file d'écriture du journal.
 */
@Module({
  imports: [AuthModule, PontModule, TransfertsModule],
  controllers: [AvanceesController, MiniaturesPublicController],
  providers: [AvanceesService],
})
export class AvanceesModule {}
