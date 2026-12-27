import {
  Body,
  Controller,
  HttpCode,
  HttpStatus,
  Post,
  Res,
  UseGuards,
} from '@nestjs/common';
import type { Response } from 'express';
import {
  GameSignatureGuard,
  LimiteJeuRoute,
  repondreSigne,
  ServeurJeu,
  SignerReponseJeu,
} from '../game/game-signature.guard';
import type { SignerReponse } from '../game/game-signature.service';
import { ConsoleService } from './console.service';
import { EchangeConsoleDto } from './dto/console.dto';

/**
 * Route appelée par le plugin RebornConsole de chaque serveur de jeu, hors JWT,
 * signée dans les deux sens (PANEL_V3 §6.1 ; contrat : game-signature.ts).
 */
@Controller('game/console')
@UseGuards(GameSignatureGuard)
export class ConsoleJeuController {
  constructor(private readonly console: ConsoleService) {}

  @Post('echange')
  @HttpCode(HttpStatus.OK)
  @LimiteJeuRoute('console', 90)
  echange(
    @Body() dto: EchangeConsoleDto,
    @ServeurJeu() serveur: string,
    @SignerReponseJeu() signer: SignerReponse,
    @Res() res: Response,
  ): void {
    repondreSigne(res, signer, this.console.echanger(dto, serveur));
  }
}
