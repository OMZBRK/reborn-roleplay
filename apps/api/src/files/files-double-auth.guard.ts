import { CanActivate, ExecutionContext, Injectable } from '@nestjs/common';
import type { RequestUser } from '../auth/current-user.decorator';
import { refusDoubleAuth } from '../auth/double-auth';
import { FilesService } from './files.service';

/**
 * Modifier un fichier du serveur ou recharger un plugin exige une session
 * ouverte avec le code à six chiffres (PANEL_V3 §5) : un fichier de plugin peut
 * lancer une commande, au même titre que la console. Après JwtAuthGuard et
 * RolesGuard ; un jeton du launcher lit les fichiers sans rien changer.
 */
@Injectable()
export class FilesDoubleAuthGuard implements CanActivate {
  constructor(private readonly files: FilesService) {}

  async canActivate(context: ExecutionContext): Promise<boolean> {
    const { user } = context.switchToHttp().getRequest<{ user: RequestUser }>();
    const manque = await this.files.manqueDoubleAuth(user);
    if (manque) throw refusDoubleAuth(manque);
    return true;
  }
}
