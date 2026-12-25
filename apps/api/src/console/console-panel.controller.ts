import {
  Body,
  Controller,
  Get,
  Header,
  Param,
  Post,
  Query,
  UseGuards,
} from '@nestjs/common';
import { ExigeCapacite } from '../auth/capacite.decorator';
import { CurrentUser } from '../auth/current-user.decorator';
import type { RequestUser } from '../auth/current-user.decorator';
import { JwtAuthGuard } from '../auth/jwt-auth.guard';
import { RolesGuard } from '../auth/roles.guard';
import { ConsoleService } from './console.service';
import {
  EnvoyerCommandeDto,
  HistoriqueConsoleQueryDto,
  LignesConsoleQueryDto,
} from './dto/console.dto';

/**
 * Console du panel staff (PANEL_V3 §6.2). La capacité ouvre la page ; le
 * serveur et la commande sont tranchés par console.regles.ts.
 */
@Controller('admin/console')
@UseGuards(JwtAuthGuard, RolesGuard)
@ExigeCapacite('console.voir')
export class ConsolePanelController {
  constructor(private readonly console: ConsoleService) {}

  @Get()
  lister(@CurrentUser() user: RequestUser) {
    return this.console.lister(user);
  }

  @Get(':serveur/lignes')
  @Header('Cache-Control', 'no-store')
  lignes(
    @Param('serveur') serveur: string,
    @Query() query: LignesConsoleQueryDto,
    @CurrentUser() user: RequestUser,
  ) {
    return this.console.lignes(user.role, serveur, query);
  }

  @Post(':serveur/commandes')
  @ExigeCapacite('console.executer')
  envoyer(
    @Param('serveur') serveur: string,
    @Body() dto: EnvoyerCommandeDto,
    @CurrentUser() user: RequestUser,
  ) {
    return this.console.envoyer(user, serveur, dto);
  }

  @Get(':serveur/commandes')
  historique(
    @Param('serveur') serveur: string,
    @Query() query: HistoriqueConsoleQueryDto,
    @CurrentUser() user: RequestUser,
  ) {
    return this.console.historique(user.role, serveur, query.limite ?? 50);
  }
}
