import { Get, Header, Injectable, Param, Query } from '@nestjs/common';
import { CurrentUser } from '../auth/current-user.decorator';
import type { RequestUser } from '../auth/current-user.decorator';
import {
  manqueDoubleAuth,
  refusDoubleAuth,
  type RaisonDoubleAuth,
} from '../auth/double-auth';
import type { Brut } from '../console/console.echange';
import { PrismaService } from '../prisma/prisma.service';
import { OrdresModuleQueryDto, VoirModuleQueryDto } from './pont.dto';
import {
  conflit,
  PontService,
  type ModulePont,
  type NouvelOrdre,
  type OrdreEnvoye,
  type PresencePont,
  type VuePont,
} from './pont.service';

export interface ListeServeurs {
  /** Ce qui empêche cette session de changer quoi que ce soit, null sinon. */
  raison: RaisonDoubleAuth | null;
  serveurs: Array<PresencePont & { id: string }>;
}

/** Ce que le pont sait du module, son état et son détail lus champ par champ. */
export type VueModule<E, D> = Omit<VuePont, 'etat' | 'detail'> & {
  etat: E | null;
  /** Null si la page a déjà celui de cette empreinte. */
  detail: D | null;
  ordres: OrdreEnvoye[];
};

export interface OrdreAccepte {
  id: string;
  action: string;
  expireA: number;
}

type Prepare = Omit<NouvelOrdre, 'action' | 'acteurId' | 'acteur'>;

/** Ordres montrés avec l'état ; la suite est à `…/ordres`. */
const DERNIERS_ORDRES = 10;

/**
 * Page du panel branchée sur un module du pont : ce que partagent les créatures,
 * la carte, la météo et les lumières. Le droit et la forme des corps sont déjà
 * contrôlés (capacité, DTO) ; ici, le reste, dans l'ordre du §5.3 de
 * CREATURES.md. Le pont garde l'état et les ordres.
 */
@Injectable()
export abstract class PagePont<E, D> {
  protected abstract readonly module: ModulePont;
  protected abstract readonly lireEtat: (brut: Brut | null) => E | null;
  /** Null : illisible, ce qui vaut un détail pas encore arrivé. */
  protected abstract readonly lireDetail: (brut: Brut | null) => D | null;

  constructor(
    private readonly prisma: PrismaService,
    protected readonly pont: PontService,
  ) {}

  // ──────────────────────────── Lire ────────────────────────────

  async lister(user: RequestUser): Promise<ListeServeurs> {
    const { manque } = await this.compte(user);
    return {
      raison: manque,
      serveurs: this.pont.serveursConnus().map((id) => ({
        id,
        ...this.pont.presence(id, this.module),
      })),
    };
  }

  voir(
    _user: RequestUser,
    serveur: string,
    empreinte?: string,
  ): Promise<object> {
    return this.vue(serveur, empreinte);
  }

  /** L'appeler, c'est regarder : le serveur envoie alors son état. */
  protected async vue(
    serveur: string,
    empreinte?: string,
  ): Promise<VueModule<E, D>> {
    this.pont.exigerServeur(serveur);
    this.pont.regarder(serveur, this.module);
    const ordres = await this.pont.ordres(
      serveur,
      this.module,
      DERNIERS_ORDRES,
    );
    const vue = this.pont.vue(serveur, this.module);
    const dejaLa = vue.empreinte !== null && vue.empreinte === empreinte;
    const detail = dejaLa ? null : this.lireDetail(vue.detail);
    return {
      ...vue,
      etat: this.lireEtat(vue.etat),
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
    return { ordres: await this.pont.ordres(serveur, this.module, limite) };
  }

  /** Dernier détail reçu, null s'il n'est pas arrivé. */
  protected detailConnu(serveur: string): D | null {
    return this.lireDetail(this.pont.vue(serveur, this.module).detail);
  }

  // ──────────────────────────── Ordonner ────────────────────────────

  /** Contrôles communs, puis envoi (journal compris). `urgence` : débit à part. */
  protected async ordonner(
    user: RequestUser,
    serveur: string,
    action: string,
    preparer: () => Prepare,
    { urgence = false, aConfirmer = null as string | null } = {},
  ): Promise<OrdreAccepte> {
    this.pont.exigerServeur(serveur);
    const { manque, pseudo } = await this.compte(user);
    if (manque) throw refusDoubleAuth(manque);
    this.pont.compter(user.sub, urgence);
    if (aConfirmer) throw conflit('CONFIRMATION_REQUISE', aConfirmer);
    this.pont.exigerPret(serveur, this.module);
    return this.pont.envoyer(serveur, this.module, {
      ...preparer(),
      action,
      acteurId: user.sub,
      acteur: pseudo,
    });
  }

  /** Ordre dont le jeu contrôle seul le contenu : le journal garde ce qui part. */
  protected transmettre(
    user: RequestUser,
    serveur: string,
    action: string,
    corps: object,
    resume: string,
    aussi: Record<string, unknown> = {},
  ): Promise<OrdreAccepte> {
    // Un DTO porte ses champs absents à `undefined` : la base les perdrait, et
    // le hachage du journal ne se vérifierait plus.
    const donnees = JSON.parse(JSON.stringify(corps)) as object;
    return this.ordonner(user, serveur, action, () => ({
      donnees,
      resume,
      metadata: { donnees, ...aussi },
    }));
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

/** Lectures d'une telle page. La classe qui en hérite pose les gardes et la capacité. */
export abstract class PagePontController {
  constructor(private readonly page: PagePont<unknown, unknown>) {}

  @Get()
  lister(@CurrentUser() user: RequestUser) {
    return this.page.lister(user);
  }

  @Get(':serveur')
  @Header('Cache-Control', 'no-store')
  voir(
    @Param('serveur') serveur: string,
    @Query() query: VoirModuleQueryDto,
    @CurrentUser() user: RequestUser,
  ) {
    return this.page.voir(user, serveur, query.empreinte);
  }

  @Get(':serveur/ordres')
  ordres(
    @Param('serveur') serveur: string,
    @Query() query: OrdresModuleQueryDto,
  ) {
    return this.page.ordres(serveur, query.limite ?? 20);
  }
}
