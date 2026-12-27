import { BadRequestException, Injectable } from '@nestjs/common';
import { aCapacite } from '../auth/capacites';
import type { RequestUser } from '../auth/current-user.decorator';
import { PagePont, type OrdreAccepte, type VueModule } from '../pont/pont.page';
import { conflit, etatInconnu } from '../pont/pont.service';
import {
  lireDetailCreatures,
  lireEtatCreatures,
  type DetailCreatures,
  type Espece,
  type EtatCreatures,
} from './creatures.lecture';
import {
  bornerChangements,
  changementsMondes,
  changementsPlafonds,
  changementsRegles,
  DISTANCE_PAR_DEFAUT,
  MODULE_CREATURES,
  resumeApparaitre,
  resumeMondes,
  resumePause,
  resumePlafonds,
  resumeRegles,
  resumeRetirer,
  type Changement,
  type Lieu,
} from './creatures.regles';
import type {
  ApparaitreDto,
  LieuDto,
  MondesDto,
  PauseCreaturesDto,
  PlafondsDto,
  ReglesDto,
  RetirerDto,
} from './dto/creatures.dto';

/**
 * Page « Créatures » du panel (docs/technique/CREATURES.md §5) : ce qu'elle a en
 * propre, le reste est dans `PagePont`.
 */
@Injectable()
export class CreaturesService extends PagePont<EtatCreatures, DetailCreatures> {
  protected readonly module = MODULE_CREATURES;
  protected readonly lireEtat = lireEtatCreatures;
  protected readonly lireDetail = lireDetailCreatures;

  async voir(
    user: RequestUser,
    serveur: string,
    empreinte?: string,
  ): Promise<VueModule<EtatCreatures, DetailCreatures>> {
    const vue = await this.vue(serveur, empreinte);
    // Qui est en ligne ne sert qu'à choisir près de qui poser une créature.
    if (vue.etat && !aCapacite(user.role, 'creatures.poser')) {
      vue.etat.joueurs = [];
    }
    return vue;
  }

  // ──────────────────────────── Ordonner ────────────────────────────

  pause(user: RequestUser, serveur: string, { pause }: PauseCreaturesDto) {
    // Ni catalogue ni version : la pause doit marcher même si l'état manque.
    return this.ordonner(
      user,
      serveur,
      'pause',
      () => ({
        donnees: { pause },
        resume: resumePause(pause),
        metadata: { pause },
      }),
      { urgence: true },
    );
  }

  apparaitre(user: RequestUser, serveur: string, dto: ApparaitreDto) {
    return this.ordonner(user, serveur, 'apparaitre', () => {
      const { nombre, dureeMin } = dto;
      const { catalogue } = this.detail(serveur);
      const espece = trouver(catalogue.especes, dto.espece);
      if (espece.probleme) {
        throw new BadRequestException(
          `espece : ${espece.nom} est en panne sur ce serveur.`,
        );
      }
      const lieu = enLieu(dto.lieu);
      let pseudo: string | null = null;
      if (lieu.type === 'joueur') {
        pseudo = this.pseudo(serveur, lieu.uuid);
      } else if (!catalogue.mondes.includes(lieu.monde)) {
        throw mondeInconnu('lieu.monde', lieu.monde);
      }
      const duree = dureeMin === undefined ? {} : { dureeMin };
      return {
        donnees: { espece: espece.id, nombre, ...duree, lieu },
        resume: resumeApparaitre(espece, nombre, lieu, pseudo),
        metadata: {
          espece: espece.id,
          nombre,
          ...duree,
          // Le pseudo, jamais les coordonnées du joueur.
          lieu: lieu.type === 'joueur' ? { ...lieu, pseudo } : lieu,
        },
      };
    });
  }

  retirer(user: RequestUser, serveur: string, dto: RetirerDto) {
    const { origine } = dto;
    const confirmer = dto.espece === null && dto.confirme !== true;
    return this.ordonner(
      user,
      serveur,
      'retirer',
      () => {
        // Tout retirer marche même si le catalogue n'est pas arrivé.
        const espece =
          dto.espece === null
            ? null
            : trouver(this.detail(serveur).catalogue.especes, dto.espece);
        const donnees = { espece: espece?.id ?? null, origine };
        return {
          donnees,
          resume: resumeRetirer(espece, origine),
          metadata: donnees,
        };
      },
      {
        aConfirmer: confirmer
          ? 'Toutes les créatures vont être retirées : confirme pour continuer.'
          : null,
      },
    );
  }

  plafonds(user: RequestUser, serveur: string, dto: PlafondsDto) {
    return this.regler(user, serveur, 'plafonds', dto.versionBase, (d) => {
      const apres = { joueur: dto.joueur, serveur: dto.serveur };
      return {
        donnees: apres,
        resume: () => resumePlafonds(apres),
        changements: changementsPlafonds(d.regles.plafonds, apres),
      };
    });
  }

  mondes(user: RequestUser, serveur: string, dto: MondesDto) {
    return this.regler(user, serveur, 'mondes', dto.versionBase, (d) => {
      const zonesInterdites = dto.zonesInterdites.map((z) => ({
        nom: z.nom.trim(),
        monde: z.monde,
        // Coins remis dans l'ordre : une zone tracée à l'envers protège aussi.
        x1: Math.min(z.x1, z.x2),
        z1: Math.min(z.z1, z.z2),
        x2: Math.max(z.x1, z.x2),
        z2: Math.max(z.z1, z.z2),
      }));
      // Un monde déjà réglé peut être déchargé pour l'instant : il reste permis.
      const permis = new Set([
        ...d.catalogue.mondes,
        ...d.regles.mondes,
        ...d.regles.zonesInterdites.map((z) => z.monde),
      ]);
      for (const m of dto.mondes) {
        if (!permis.has(m)) throw mondeInconnu('mondes', m);
      }
      for (const z of zonesInterdites) {
        if (!permis.has(z.monde))
          throw mondeInconnu('zonesInterdites', z.monde);
      }
      const apres = { mondes: dto.mondes, zonesInterdites };
      return {
        donnees: apres,
        resume: () => resumeMondes(apres.mondes, zonesInterdites),
        changements: changementsMondes(d.regles, apres),
      };
    });
  }

  regles(user: RequestUser, serveur: string, dto: ReglesDto) {
    return this.regler(user, serveur, 'regles', dto.versionBase, (d) => {
      // Un groupe vide vaut un groupe absent.
      const groupes = dto.groupes
        .filter((g) => g.apparitions.length > 0)
        .map((g) => ({
          id: g.id,
          apparitions: g.apparitions.map((a) => ({
            espece: a.espece,
            quantite: a.quantite,
            habitat: a.habitat,
            groupeMin: a.groupeMin,
            groupeMax: a.groupeMax,
            repeuplementMin: a.repeuplementMin,
          })),
        }));
      // Une espèce déjà réglée dont le fichier a disparu reste permise : le
      // reste de la page s'enregistre, et le plugin tranche.
      const permises = new Set([
        ...d.catalogue.especes.map((e) => e.id),
        ...d.regles.groupes.flatMap((g) => g.apparitions.map((a) => a.espece)),
      ]);
      for (const a of groupes.flatMap((g) => g.apparitions)) {
        if (!permises.has(a.espece)) throw especeInconnue('groupes', a.espece);
      }
      return {
        donnees: { groupes },
        resume: resumeRegles,
        changements: changementsRegles(d.regles.groupes, groupes, d.catalogue),
      };
    });
  }

  /** Un réglage : refusé si quelqu'un l'a changé depuis que la page l'a lu. */
  private regler(
    user: RequestUser,
    serveur: string,
    action: string,
    versionBase: number,
    calculer: (detail: DetailCreatures) => {
      donnees: object;
      resume: (changements: number) => string;
      changements: Changement[];
    },
  ): Promise<OrdreAccepte> {
    return this.ordonner(user, serveur, action, () => {
      const detail = this.detail(serveur);
      const { donnees, resume, changements } = calculer(detail);
      if (detail.regles.version !== versionBase) {
        throw conflit(
          'REGLAGES_CHANGES',
          'Quelqu’un a changé les réglages entre-temps. Recharge la page.',
        );
      }
      return {
        donnees: { versionBase, ...donnees },
        resume: resume(changements.length),
        metadata: { versionBase, changements: bornerChangements(changements) },
      };
    });
  }

  // ──────────────────────────── Outils ────────────────────────────

  /** Réglages et catalogue connus, ou 409 s'ils ne sont pas encore arrivés. */
  private detail(serveur: string): DetailCreatures {
    const detail = this.detailConnu(serveur);
    if (!detail) throw etatInconnu();
    return detail;
  }

  /** Pseudo d'un joueur présent, null s'il n'est pas (ou plus) dans la liste : le plugin tranche. */
  private pseudo(serveur: string, uuid: string): string | null {
    const etat = lireEtatCreatures(
      this.pont.vue(serveur, MODULE_CREATURES).etat,
    );
    const cherche = uuid.toLowerCase();
    return (
      etat?.joueurs.find((j) => j.uuid.toLowerCase() === cherche)?.pseudo ??
      null
    );
  }
}

/** Le DTO a déjà contrôlé les champs de chaque forme ; ceux de l'autre sont laissés. */
function enLieu(l: LieuDto): Lieu {
  return l.type === 'joueur'
    ? {
        type: 'joueur',
        uuid: l.uuid!,
        distance: l.distance ?? DISTANCE_PAR_DEFAUT,
      }
    : { type: 'endroit', monde: l.monde!, x: l.x!, y: l.y ?? null, z: l.z! };
}

function trouver(especes: Espece[], id: string): Espece {
  const espece = especes.find((e) => e.id === id);
  if (!espece) throw especeInconnue('espece', id);
  return espece;
}

const especeInconnue = (champ: string, id: string) =>
  new BadRequestException(
    `${champ} : la créature « ${id} » n’existe pas sur ce serveur.`,
  );

const mondeInconnu = (champ: string, monde: string) =>
  new BadRequestException(
    `${champ} : le monde « ${monde} » n’existe pas sur ce serveur.`,
  );
