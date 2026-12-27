import { Injectable } from '@nestjs/common';
import type { RequestUser } from '../auth/current-user.decorator';
import { PagePont } from '../pont/pont.page';
import { numero } from './carte.lecture';
import type {
  MeteoGlobaleDto,
  MeteoMondeDto,
  ModifierZoneDto,
  NumeroZoneDto,
  PoserZoneDto,
} from './dto/meteo.dto';
import {
  lireDetailMeteo,
  lireEtatMeteo,
  MODULE_METEO,
  NOMS_METEO,
  type DetailMeteo,
  type EtatMeteo,
} from './meteo.lecture';

/** Météo réglée depuis la carte du panel. Mondes et zones : c'est le jeu qui dit s'ils existent. */
@Injectable()
export class MeteoService extends PagePont<EtatMeteo, DetailMeteo> {
  protected readonly module = MODULE_METEO;
  protected readonly lireEtat = lireEtatMeteo;
  protected readonly lireDetail = lireDetailMeteo;

  poser(user: RequestUser, serveur: string, dto: PoserZoneDto) {
    const { dureeMin = null, nom } = dto;
    const quoi = decrire({ ...dto, dureeMin, nom: nom || undefined });
    return this.transmettre(
      user,
      serveur,
      'poser',
      dto,
      `Poser une zone de météo : ${quoi}`,
    );
  }

  modifier(user: RequestUser, serveur: string, dto: ModifierZoneDto) {
    return this.transmettre(
      user,
      serveur,
      'modifier',
      dto,
      `Modifier la zone ${this.zone(serveur, dto.id)} : ${decrire(dto)}`,
    );
  }

  retirer(user: RequestUser, serveur: string, dto: NumeroZoneDto) {
    return this.transmettre(
      user,
      serveur,
      'retirer',
      dto,
      `Retirer la zone ${this.zone(serveur, dto.id)}`,
    );
  }

  globale(user: RequestUser, serveur: string, dto: MeteoGlobaleDto) {
    const temps = large(dto);
    return this.transmettre(
      user,
      serveur,
      'globale',
      temps,
      `Météo de tout le serveur : ${decrire(temps)}`,
    );
  }

  monde(user: RequestUser, serveur: string, dto: MeteoMondeDto) {
    const { monde } = dto;
    const temps = large(dto);
    // « Clair » sans durée : le monde reprend la météo du serveur.
    const retirer = temps.type === 'clair' && temps.dureeMin === null;
    return this.transmettre(
      user,
      serveur,
      'monde',
      { monde, ...temps },
      retirer
        ? `Retirer la météo du monde ${monde}`
        : `Météo du monde ${monde} : ${decrire(temps)}`,
    );
  }

  private zone(serveur: string, id: number): string {
    return numero(id, this.detailConnu(serveur)?.zones);
  }
}

/** L'intensité d'un temps clair n'a pas de sens, et n'a pas été contrôlée. */
const large = ({ type, intensite, dureeMin = null }: MeteoGlobaleDto) =>
  type === 'clair' ? { type, dureeMin } : { type, intensite, dureeMin };

/** « blizzard, 75 %, pendant 30 min » : seulement ce que l'ordre règle. */
function decrire(d: Omit<ModifierZoneDto, 'id'>): string {
  return [
    d.type && NOMS_METEO[d.type],
    d.intensite && `${d.intensite} %`,
    d.dureeMin && `pendant ${d.dureeMin} min`,
    d.dureeMin === null && 'sans fin',
    d.rayon && `rayon ${d.rayon}`,
    d.monde && `dans ${d.monde}`,
    d.x !== undefined && `x ${d.x}`,
    d.z !== undefined && `z ${d.z}`,
    d.nom && `nommée « ${d.nom} »`,
    (d.nom === null || d.nom === '') && 'sans nom',
  ]
    .filter(Boolean)
    .join(', ');
}
