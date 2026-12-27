import {
  Body,
  Controller,
  Delete,
  Get,
  Header,
  HttpCode,
  Param,
  Post,
  Req,
  Res,
  UseGuards,
} from '@nestjs/common';
import type { Request, Response } from 'express';
import { pipeline } from 'node:stream/promises';
import { ExigeCapacite } from '../auth/capacite.decorator';
import { CurrentUser } from '../auth/current-user.decorator';
import type { RequestUser } from '../auth/current-user.decorator';
import { JwtAuthGuard } from '../auth/jwt-auth.guard';
import { RolesGuard } from '../auth/roles.guard';
import { CreerTransfertDto } from './dto/transferts.dto';
import { TransfertsService } from './transferts.service';

/**
 * Page « Transferts » du panel : échange temporaire de fichiers entre membres
 * du staff. Les octets arrivent en corps brut et repartent toujours en pièce
 * jointe, jamais affichés ni exécutés par le panel.
 */
@Controller('admin/transferts')
@UseGuards(JwtAuthGuard, RolesGuard)
@ExigeCapacite('transferts.utiliser')
export class TransfertsController {
  constructor(private readonly transferts: TransfertsService) {}

  @Get()
  lister(@CurrentUser() user: RequestUser) {
    return this.transferts.lister(user);
  }

  @Get('destinataires')
  destinataires(@CurrentUser() user: RequestUser) {
    return this.transferts.destinataires(user);
  }

  @Get('compteur')
  compteur(@CurrentUser() user: RequestUser) {
    return this.transferts.compteur(user);
  }

  @Post()
  creer(@Body() dto: CreerTransfertDto, @CurrentUser() user: RequestUser) {
    return this.transferts.creer(user, dto);
  }

  @Post(':id/fichiers/:fid')
  deposer(
    @Param('id') id: string,
    @Param('fid') fid: string,
    @Req() req: Request,
    @CurrentUser() user: RequestUser,
  ) {
    return this.transferts.deposer(user, id, fid, req);
  }

  @Post(':id/envoyer')
  @HttpCode(200)
  envoyer(@Param('id') id: string, @CurrentUser() user: RequestUser) {
    return this.transferts.envoyer(user, id);
  }

  @Get(':id/fichiers/:fid')
  @Header('Cache-Control', 'no-store')
  @Header('X-Content-Type-Options', 'nosniff')
  async telecharger(
    @Param('id') id: string,
    @Param('fid') fid: string,
    @CurrentUser() user: RequestUser,
    @Res() res: Response,
  ): Promise<void> {
    const { fichier, nom, taille } = await this.transferts.ouvrir(
      user,
      id,
      fid,
    );
    res.attachment(nom).set({
      'Content-Type': 'application/octet-stream',
      'Content-Length': String(taille),
    });
    try {
      await pipeline(fichier.createReadStream(), res);
    } catch {
      // Coupé en route : la connexion est fermée, rien n'est noté.
      return;
    } finally {
      // Client déjà parti : le flux n'a pas commencé, il ne la ferme pas.
      await fichier.close().catch(() => undefined);
    }
    // Express sert aussi HEAD par ici, sans envoyer le fichier.
    if (res.req.method === 'GET')
      await this.transferts.noterTelechargement(user, id, fid);
  }

  @Post(':id/confirmer')
  @HttpCode(200)
  confirmer(@Param('id') id: string, @CurrentUser() user: RequestUser) {
    return this.transferts.confirmer(user, id);
  }

  @Delete(':id')
  retirer(@Param('id') id: string, @CurrentUser() user: RequestUser) {
    return this.transferts.retirer(user, id);
  }
}
