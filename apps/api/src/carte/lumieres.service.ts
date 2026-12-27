import { Injectable } from '@nestjs/common';
import type { RequestUser } from '../auth/current-user.decorator';
import { PagePont } from '../pont/pont.page';
import { lireEtatCarte, MODULE_CARTE, numero } from './carte.lecture';
import type {
  AllumerDto,
  LieuLumiereDto,
  ModifierLumiereDto,
  NumerosLumieresDto,
  PoserLumiereDto,
} from './dto/lumieres.dto';
import {
  lireDetailLumieres,
  lireEtatLumieres,
  MODULE_LUMIERES,
  type DetailLumieres,
  type EtatLumieres,
} from './lumieres.lecture';

/** Lumières posées depuis la carte du panel. Mondes et lumières : c'est le jeu qui dit s'ils existent. */
@Injectable()
export class LumieresService extends PagePont<EtatLumieres, DetailLumieres> {
  protected readonly module = MODULE_LUMIERES;
  protected readonly lireEtat = lireEtatLumieres;
  protected readonly lireDetail = lireDetailLumieres;

  poser(user: RequestUser, serveur: string, dto: PoserLumiereDto) {
    const { niveau, nom } = dto;
    const lieu = enLieu(dto.lieu);
    const pseudo = lieu.uuid && this.pseudo(serveur, lieu.uuid);
    const ou = lieu.uuid
      ? `près ${pseudo ? `de ${pseudo}` : 'd’un joueur'}`
      : `dans ${lieu.monde}, x ${lieu.x}, z ${lieu.z}`;
    return this.transmettre(
      user,
      serveur,
      'poser',
      { lieu, niveau, nom },
      `Poser une lumière de niveau ${niveau}${nom ? ` « ${nom} »` : ''} ${ou}`,
      // Le pseudo, jamais les coordonnées du joueur.
      pseudo ? { pseudo } : {},
    );
  }

  modifier(user: RequestUser, serveur: string, dto: ModifierLumiereDto) {
    const { id, niveau, nom } = dto;
    const quoi = [
      niveau && `niveau ${niveau}`,
      nom && `nommée « ${nom} »`,
      (nom === null || nom === '') && 'sans nom',
    ].filter(Boolean);
    return this.transmettre(
      user,
      serveur,
      'modifier',
      dto,
      `Modifier ${this.lumieres(serveur, [id])} : ${quoi.join(', ')}`,
    );
  }

  allumer(user: RequestUser, serveur: string, dto: AllumerDto) {
    return this.transmettre(
      user,
      serveur,
      'allumer',
      dto,
      `${dto.allumee ? 'Allumer' : 'Éteindre'} ${this.lumieres(serveur, dto.ids)}`,
    );
  }

  retirer(user: RequestUser, serveur: string, dto: NumerosLumieresDto) {
    return this.transmettre(
      user,
      serveur,
      'retirer',
      dto,
      `Retirer ${this.lumieres(serveur, dto.ids)}`,
    );
  }

  verifier(user: RequestUser, serveur: string) {
    return this.transmettre(
      user,
      serveur,
      'verifier',
      {},
      'Vérifier les lumières',
    );
  }

  private lumieres(serveur: string, ids: number[]): string {
    return ids.length > 1
      ? `${ids.length} lumières`
      : `la lumière ${numero(ids[0], this.detailConnu(serveur)?.lumieres)}`;
  }

  /** Pseudo d'un joueur vu sur la carte ; undefined s'il n'y est plus : le jeu tranche. */
  private pseudo(serveur: string, uuid: string): string | undefined {
    const etat = lireEtatCarte(this.pont.vue(serveur, MODULE_CARTE).etat);
    return etat?.joueurs.find((j) => j.uuid === uuid.toLowerCase())?.pseudo;
  }
}

/** Les champs de l'autre forme n'ont pas été contrôlés : ils restent là. */
const enLieu = ({ type, uuid, ...endroit }: LieuLumiereDto): LieuLumiereDto =>
  type === 'joueur' ? { type, uuid } : { type, ...endroit };
