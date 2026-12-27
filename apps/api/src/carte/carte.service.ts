import { Injectable } from '@nestjs/common';
import type { RequestUser } from '../auth/current-user.decorator';
import { PagePont, type VueModule } from '../pont/pont.page';
import { PontService } from '../pont/pont.service';
import { PrismaService } from '../prisma/prisma.service';
import {
  lireEtatCarte,
  LIMITES,
  MODULE_CARTE,
  type EtatCarte,
} from './carte.lecture';
import {
  adresseTuiles,
  empreinteMonde,
  TuilesService,
  type Tuile,
} from './carte.tuiles';
import type { DessinerDto } from './dto/carte.dto';

export type VueCarte = Omit<
  VueModule<EtatCarte, never>,
  'etat' | 'detail' | 'empreinte'
> &
  Omit<EtatCarte, 'mondes'> & {
    /** Des tuiles : la page la renvoie à la lecture suivante. */
    empreinte: string;
    mondes: Array<{
      nom: string;
      dessinable: boolean;
      /** Annoncé par le serveur ; sinon, sa carte seule reste. */
      charge: boolean;
      /** Adresse signée d'une image, où mettre {x}, {z} et {v}. */
      adresse: string;
      /** Null si la page a déjà celles de cette empreinte. */
      tuiles: Tuile[] | null;
    }>;
    limites: typeof LIMITES;
  };

/** Page « Carte » du panel : le module `carte` de RebornConsole, et les images qu'il a envoyées. */
@Injectable()
export class CarteService extends PagePont<EtatCarte, never> {
  protected readonly module = MODULE_CARTE;
  protected readonly lireEtat = lireEtatCarte;
  /** Il ne dit que ses limites, contrôlées ici aussi. */
  protected readonly lireDetail = () => null;

  constructor(
    prisma: PrismaService,
    pont: PontService,
    private readonly tuiles: TuilesService,
  ) {
    super(prisma, pont);
  }

  async voir(
    _user: RequestUser,
    serveur: string,
    empreinte?: string,
  ): Promise<VueCarte> {
    // eslint-disable-next-line @typescript-eslint/no-unused-vars -- toujours null, la page ne le lit pas
    const { etat, detail, ...vue } = await this.vue(serveur);
    const annonces = etat?.mondes ?? [];
    const carte = await this.tuiles.carte(
      serveur,
      annonces.map((m) => m.nom),
    );
    const mondes = new Map(
      annonces.map((m) => [m.nom, { ...m, charge: true }]),
    );
    // Monde déchargé, ou serveur muet depuis le démarrage de l'API : sa carte reste.
    for (const { nom } of carte.mondes.values()) {
      if (nom && !mondes.has(nom)) {
        mondes.set(nom, { nom, dessinable: true, charge: false });
      }
    }
    return {
      ...vue,
      empreinte: carte.empreinte,
      mondes: [...mondes.values()].map((m) => {
        const dossier = empreinteMonde(m.nom);
        return {
          ...m,
          adresse: adresseTuiles(serveur, dossier),
          tuiles:
            carte.empreinte === empreinte
              ? null
              : [...(carte.mondes.get(dossier)?.tuiles.values() ?? [])],
        };
      }),
      joueurs: etat?.joueurs ?? [],
      travail: etat?.travail ?? null,
      attente: etat?.attente ?? 0,
      limites: LIMITES,
    };
  }

  dessiner(user: RequestUser, serveur: string, dto: DessinerDto) {
    const { monde, x, z, rayon } = dto;
    return this.transmettre(
      user,
      serveur,
      'dessiner',
      dto,
      `Dessiner la carte de ${monde} : ${rayon} blocs autour de ${x}, ${z}`,
    );
  }

  arreter(user: RequestUser, serveur: string) {
    return this.transmettre(
      user,
      serveur,
      'arreter',
      {},
      'Arrêter le dessin de la carte',
    );
  }
}
