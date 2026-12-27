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
import { TuilesService } from './carte.tuiles';
import { TuileDto } from './dto/carte.dto';

/** Tuiles de la carte envoyées par RebornConsole : même signature que son échange, dans les deux sens. */
@Controller('game/carte')
@UseGuards(GameSignatureGuard)
export class CarteJeuController {
  constructor(private readonly tuiles: TuilesService) {}

  /** RebornConsole en envoie une par seconde au plus. */
  @Post('tuiles')
  @HttpCode(HttpStatus.OK)
  @LimiteJeuRoute('carte', 120)
  async recevoir(
    @Body() dto: TuileDto,
    @ServeurJeu() serveur: string,
    @SignerReponseJeu() signer: SignerReponse,
    @Res() res: Response,
  ): Promise<void> {
    await this.tuiles.ranger(serveur, dto);
    repondreSigne(res, signer, {});
  }
}
