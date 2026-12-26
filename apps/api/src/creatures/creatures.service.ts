import { BadRequestException, Injectable } from '@nestjs/common';
import { aCapacite } from '../auth/capacites';
import type { RequestUser } from '../auth/current-user.decorator';
import {
  manqueDoubleAuth,
  refusDoubleAuth,
  type RaisonDoubleAuth,
} from '../auth/double-auth';
import {
  conflit,
  etatInconnu,
  PontService,
  type Installation,
  type NouvelOrdre,
  type OrdreEnvoye,
} from '../pont/pont.service';
import { PrismaService } from '../prisma/prisma.service';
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

export interface ListeCreatures {
  /** Ce qui empêche cette session de changer quoi que ce soit, null sinon. */
  raison: RaisonDoubleAuth | null;
  serveurs: Array<{
    id: string;
    enLigne: boolean;
    derniereNouvelle: number | null;
    installation: Installation;
    versionPlugin: string | null;
  }>;
}

export interface VueCreatures {
  enLigne: boolean;
  derniereNouvelle: number | null;
  installation: Installation;
  versionPlugin: string | null;
  /** Retard du jeu en millisecondes ; au-delà de quelques secondes, il est figé. */
  retardMs: number;
  /** Heure où le serveur a relevé cet état. */
  etatA: number | null;
  /** `joueurs` est vide pour un grade qui ne pose pas de créature. */
  etat: EtatCreatures | null;
  empreinte: string | null;
  /** Null si la page a déjà celui de cette empreinte. */
  detail: DetailCreatures | null;
  ordres: OrdreEnvoye[];
}

export interface OrdreAccepte {
  id: string;
  action: string;
  expireA: number;
}

/** Ordres montrés avec l'état ; la suite est à `…/ordres`. */
const DERNIERS_ORDRES = 10;

type Prepare = Omit<NouvelOrdre, 'action' | 'acteurId' | 'acteur'>;

/**
 * Page « Créatures » du panel (docs/technique/CREATURES.md §5). Le droit et la
 * forme des corps sont déjà contrôlés (capacité, DTO) ; ici, le reste, dans
 * l'ordre du §5.3. Le pont garde l'état et les ordres.
 */
@Injectable()
export class CreaturesService {
  constructor(
    private readonly prisma: PrismaService,
    private readonly pont: PontService,
  ) {}

  // ──────────────────────────── Lire ────────────────────────────

  async lister(user: RequestUser): Promise<ListeCreatures> {
    const { manque } = await this.compte(user);
    return {
      raison: manque,
      serveurs: this.pont.serveursConnus().map((id) => ({
        id,
        ...this.pont.presence(id, MODULE_CREATURES),
      })),
    };
  }

  /** Appeler cette route, c'est regarder : le serveur envoie alors son état. */
  async voir(
    user: RequestUser,
    serveur: string,
    empreinte?: string,
  ): Promise<VueCreatures> {
    this.pont.exigerServeur(serveur);
    this.pont.regarder(serveur, MODULE_CREATURES);
    const ordres = await this.pont.ordres(
      serveur,
      MODULE_CREATURES,
      DERNIERS_ORDRES,
    );
    const vue = this.pont.vue(serveur, MODULE_CREATURES);
    const dejaLa = vue.empreinte !== null && vue.empreinte === empreinte;
    const detail = dejaLa ? null : lireDetailCreatures(vue.detail);
    const etat = lireEtatCreatures(vue.etat);
    // Qui est en ligne ne sert qu'à choisir près de qui poser une créature :
    // Game designer et Développeur n'ont pas accès aux joueurs.
    if (etat && !aCapacite(user.role, 'creatures.poser')) etat.joueurs = [];
    return {
      ...vue,
      etat,
      // Un détail illisible vaut un détail pas encore arrivé.
      empreinte: dejaLa || detail ? vue.empreinte : null,
      detail,
      ordres,
    };
  }

  async ordres(
    serveur: string,
    limite: number,
  ): Promise<{ ordres: OrdreEnvoye[] }> {
    this.pont.exigerServeur(serveur);
    return {
      ordres: await this.pont.ordres(serveur, MODULE_CREATURES, limite),
    };
  }

  // ──────────────────────────── Ordonner ────────────────────────────

  pause(user: RequestUser, serveur: string, { pause }: PauseCreaturesDto) {
    // Ni catalogue ni version : la pause doit marcher même si l'état manque.
    return this.ordonner(user, serveur, 'pause', () => ({
      donnees: { pause },
      resume: resumePause(pause),
      metadata: { pause },
    }));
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
      confirmer
        ? 'Toutes les créatures vont être retirées : confirme pour continuer.'
        : null,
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

  /** Contrôles communs, dans l'ordre du §5.3, puis envoi (journal compris). */
  private async ordonner(
    user: RequestUser,
    serveur: string,
    action: string,
    preparer: () => Prepare,
    aConfirmer: string | null = null,
  ): Promise<OrdreAccepte> {
    this.pont.exigerServeur(serveur);
    const { manque, pseudo } = await this.compte(user);
    if (manque) throw refusDoubleAuth(manque);
    this.pont.compter(user.sub, action === 'pause');
    if (aConfirmer) throw conflit('CONFIRMATION_REQUISE', aConfirmer);
    this.pont.exigerPret(serveur, MODULE_CREATURES);
    return this.pont.envoyer(serveur, MODULE_CREATURES, {
      ...preparer(),
      action,
      acteurId: user.sub,
      acteur: pseudo,
    });
  }

  // ──────────────────────────── Outils ────────────────────────────

  /** Réglages et catalogue connus, ou 409 s'ils ne sont pas encore arrivés. */
  private detail(serveur: string): DetailCreatures {
    const detail = lireDetailCreatures(
      this.pont.vue(serveur, MODULE_CREATURES).detail,
    );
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

  /** Pseudo, et ce qui manque à cette session ; relus en base à chaque appel. */
  private async compte(
    user: RequestUser,
  ): Promise<{ manque: RaisonDoubleAuth | null; pseudo: string }> {
    const u = await this.prisma.user.findUnique({
      where: { id: user.sub },
      select: { twoFactorEnabled: true, minecraftUsername: true },
    });
    return {
      manque: manqueDoubleAuth(user, u?.twoFactorEnabled ?? false),
      pseudo: u?.minecraftUsername ?? '',
    };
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
