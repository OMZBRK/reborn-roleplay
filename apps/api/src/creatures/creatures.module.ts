import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module';
import { PontModule } from '../pont/pont.module';
import { CreaturesController } from './creatures.controller';
import { CreaturesService } from './creatures.service';

/** Page « Créatures » du panel (docs/technique/CREATURES.md §5). Prisma est global. */
@Module({
  imports: [AuthModule, PontModule],
  controllers: [CreaturesController],
  providers: [CreaturesService],
})
export class CreaturesModule {}
