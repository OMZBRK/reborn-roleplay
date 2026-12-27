import { Module } from '@nestjs/common';
import { ConfigModule } from '@nestjs/config';
import { ScheduleModule } from '@nestjs/schedule';
import { AdminModule } from './admin/admin.module';
import { AppController } from './app.controller';
import { AppService } from './app.service';
import { AuditModule } from './audit/audit.module';
import { AuthModule } from './auth/auth.module';
import { AvanceesModule } from './avancees/avancees.module';
import { CarteModule } from './carte/carte.module';
import { ConsoleModule } from './console/console.module';
import { CreaturesModule } from './creatures/creatures.module';
import { DiscordAuthModule } from './discord/discord.module';
import { DouaneModule } from './douane/douane.module';
import { FilesModule } from './files/files.module';
import { GameModule } from './game/game.module';
import { LoreModule } from './lore/lore.module';
import { ManifestModule } from './manifest/manifest.module';
import { MeModule } from './me/me.module';
import { MenuModule } from './menu/menu.module';
import { ModrinthModule } from './modrinth/modrinth.module';
import { PatchnotesModule } from './patchnotes/patchnotes.module';
import { PlayModule } from './play/play.module';
import { PrismaModule } from './prisma/prisma.module';
import { ReleasesModule } from './releases/releases.module';
import { RulesModule } from './rules/rules.module';
import { SecurityModule } from './security/security.module';
import { ServerStatusModule } from './server-status/server-status.module';
import { ShotsModule } from './shots/shots.module';
import { StaffModule } from './staff/staff.module';
import { StaffMessagesModule } from './staff-messages/staff-messages.module';
import { TicketsModule } from './tickets/tickets.module';
import { TransfertsModule } from './transferts/transferts.module';
import { UploadModule } from './upload/upload.module';
import { WebhooksModule } from './webhooks/webhooks.module';
import { WhitelistModule } from './whitelist/whitelist.module';
import { WikiModule } from './wiki/wiki.module';

@Module({
  imports: [
    ConfigModule.forRoot({
      isGlobal: true,
      envFilePath: ['.env', '../../.env'],
    }),
    ScheduleModule.forRoot(),
    PrismaModule,
    AdminModule,
    AuditModule,
    AuthModule,
    AvanceesModule,
    CarteModule,
    ConsoleModule,
    CreaturesModule,
    DiscordAuthModule,
    DouaneModule,
    FilesModule,
    GameModule,
    LoreModule,
    ManifestModule,
    MeModule,
    MenuModule,
    ModrinthModule,
    PatchnotesModule,
    PlayModule,
    ReleasesModule,
    RulesModule,
    SecurityModule,
    ServerStatusModule,
    ShotsModule,
    StaffModule,
    StaffMessagesModule,
    TicketsModule,
    TransfertsModule,
    UploadModule,
    WebhooksModule,
    WhitelistModule,
    WikiModule,
  ],
  controllers: [AppController],
  providers: [AppService],
})
export class AppModule {}
