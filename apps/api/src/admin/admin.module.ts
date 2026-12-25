import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module';
import { MeModule } from '../me/me.module';
import { OralSlotsModule } from '../oral-slots/oral-slots.module';
import { StaffModule } from '../staff/staff.module';
import { TicketsModule } from '../tickets/tickets.module';
import { WhitelistModule } from '../whitelist/whitelist.module';
import { AdminController } from './admin.controller';
import { AdminService } from './admin.service';
import { AssignmentModule } from './assignment.module';
import { EquipeService } from './equipe.service';
import { RoleModule } from './role.module';

@Module({
  imports: [
    AuthModule,
    AssignmentModule,
    MeModule,
    OralSlotsModule,
    RoleModule,
    StaffModule,
    TicketsModule,
    WhitelistModule,
  ],
  controllers: [AdminController],
  providers: [AdminService, EquipeService],
})
export class AdminModule {}
