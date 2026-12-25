import {
  BadRequestException,
  ConflictException,
  ForbiddenException,
  HttpException,
  HttpStatus,
  Injectable,
  Logger,
  NotFoundException,
  ServiceUnavailableException,
} from '@nestjs/common';
import { Role } from '@prisma/client';
import { randomUUID } from 'node:crypto';
import { AuditService, type LogInput } from '../audit/audit.service';
import type { RequestUser } from '../auth/current-user.decorator';
import {
  manqueDoubleAuth,
  refusDoubleAuth,
  type RaisonDoubleAuth,
} from '../auth/double-auth';
import { LimiteurDebit } from '../game/game-signature';
import { GameSignatureService } from '../game/game-signature.service';
import { PrismaService } from '../prisma/prisma.service';
import {
  lireEtat,
  lireLigne,
  lireResultat,
  type EtatServeur,
  type IssuePlugin,
  type LigneConsole,
  type ReponseEchange,
} from './console.echange';
import { masquerCommande } from './console.masque';
import {
  commandesProposees,
  jugerCommande,
  voitServeur,
  type CommandeProposee,
} from './console.regles';
import type {
  EchangeConsoleDto,
  EnvoyerCommandeDto,
  LignesConsoleQueryDto,
} from './dto/console.dto';

/** Un serveur est en ligne si sa dernière nouvelle a moins de 15 s. */
export const EN_LIGNE_MS = 15_000;
/** Une commande qui n'est pas partie en 30 s ne part plus. */
export const EXPIRATION_MS = 30_000;
/** Délai laissé, après l'expiration, au retour d'une commande déjà remise. */
export const DELAI_RETOUR_MS = 15_000;
/** La page interroge chaque seconde : au-delà, plus personne ne regarde. */
export const REGARD_MS = 10_000;
/** Lignes gardées en mémoire par serveur. */
export const TAMPON_LIGNES = 2_000;
/** Commandes en attente au plus par serveur. */
export const FILE_MAX = 50;
/** Commandes par minute et par compte. */
export const COMMANDES_PAR_MINUTE = 20;

/**
 * Où en est une commande. `expiree` : jamais partie. `sans_reponse` : remise au
 * serveur, qui n'a rien rendu (normal pour `stop`), ou API redémarrée entre-temps.
 */
export type EtatCommande =
  | 'attente'
  | 'remise'
  | IssuePlugin
  | 'expiree'
  | 'sans_reponse';

interface Commande {
  id: string;
  commande: string;
  acteurId: string;
  acteur: string;
  proprietaire: boolean;
  expireA: number;
  /** Remise au serveur au moins une fois. */
  remise: boolean;
}

/** Ce que l'API sait d'un serveur depuis son démarrage : rien sur le disque. */
interface Serveur {
  session: string;
  derniereNouvelle: number;
  etat: EtatServeur;
  lignes: LigneConsole[];
  /** Commandes sans issue, par identifiant. */
  file: Map<string, Commande>;
}

interface Presence {
  enLigne: boolean;
  /** Millisecondes Unix ; null : jamais vu depuis le démarrage de l'API. */
  derniereNouvelle: number | null;
  /** Dernier état connu, même hors ligne. */
  etat: EtatServeur | null;
}

export interface ServeurConsole extends Presence {
  id: string;
  commandes: CommandeProposee[];
}

export interface ListeConsole {
  /** Ce compte peut envoyer des commandes depuis cette session. */
  peutExecuter: boolean;
  /** Ce qui l'en empêche, null sinon. */
  raison: RaisonDoubleAuth | null;
  serveurs: ServeurConsole[];
}

export interface LignesConsole extends Presence {
  session: string | null;
  lignes: LigneConsole[];
}

export interface CommandeEnvoyee {
  id: string;
  commande: string;
  acteur: string;
  /** Millisecondes Unix. */
  t: number;
  etat: EtatCommande;
  detail: string | null;
}

/**
 * Console des serveurs de jeu (PANEL_V3 §6) : le plugin RebornConsole appelle
 * `echanger`, le panel les autres méthodes. Tout tient en mémoire, une seule
 * instance de l'API ; l'historique des commandes est le journal d'audit.
 */
@Injectable()
export class ConsoleService {
  private readonly logger = new Logger(ConsoleService.name);
  private readonly serveurs = new Map<string, Serveur>();
  /** Dernière demande de lignes par serveur ; survit à un redémarrage du serveur. */
  private readonly regards = new Map<string, number>();
  private readonly limiteur = new LimiteurDebit();
  /** Écritures au journal, l'une après l'autre : chaque entrée porte le hachage de la précédente. */
  private journal: Promise<void> = Promise.resolve();

  constructor(
    private readonly prisma: PrismaService,
    private readonly audit: AuditService,
    private readonly signature: GameSignatureService,
  ) {}

  // ──────────────────────────── Serveur de jeu ────────────────────────────

  /** Un échange avec un serveur (contrat : PANEL_V3 §6.1). */
  echanger(dto: EchangeConsoleDto, id: string): ReponseEchange {
    const t = Date.now();
    const s = this.ouvrir(id, dto.session);
    s.derniereNouvelle = t;
    s.etat = lireEtat(dto.etat);

    let depuis = derniereLigne(s);
    for (const brute of dto.lignes) {
      const ligne = lireLigne(brute);
      // Un envoi répété (réponse perdue) redonne des lignes déjà connues.
      if (!ligne || ligne.n <= depuis) continue;
      s.lignes.push(ligne);
      depuis = ligne.n;
    }
    if (s.lignes.length > TAMPON_LIGNES) {
      s.lignes.splice(0, s.lignes.length - TAMPON_LIGNES);
    }

    for (const brut of dto.resultats) {
      const r = lireResultat(brut);
      const commande = r && s.file.get(r.id);
      if (commande) this.solder(id, s, commande, r.etat, r.detail);
    }
    this.solderEchues(id, s, t);

    const ecoute = t - (this.regards.get(id) ?? 0) < REGARD_MS;
    const commandes = [...s.file.values()].filter((c) => c.expireA > t);
    // Redonnées jusqu'à leur issue, au cas où la réponse se perdrait : le plugin
    // ne rejoue pas un identifiant déjà vu.
    for (const c of commandes) c.remise = true;
    return {
      commandes: commandes.map((c) => ({
        id: c.id,
        commande: c.commande,
        acteur: c.acteur,
        proprietaire: c.proprietaire,
        expireA: c.expireA,
      })),
      maintenant: t,
      ecoute,
      depuis,
      prochainMs: ecoute ? 1_000 : 5_000,
    };
  }

  /** Solde les commandes échues d'un serveur muet que personne ne regarde. */
  balayer(): void {
    const t = Date.now();
    for (const [id, s] of this.serveurs) this.solderEchues(id, s, t);
  }

  /**
   * Fiche du serveur pour cette session. Un redémarrage repart d'un tampon vide
   * et solde la file : une commande n'est jamais exécutée après coup.
   */
  private ouvrir(id: string, session: string): Serveur {
    const connu = this.serveurs.get(id);
    if (connu?.session === session) return connu;
    if (connu) {
      for (const c of connu.file.values()) this.solderSansIssue(id, connu, c);
    }
    const neuf: Serveur = {
      session,
      derniereNouvelle: 0,
      etat: lireEtat({}),
      lignes: [],
      file: new Map(),
    };
    this.serveurs.set(id, neuf);
    return neuf;
  }

  private solderEchues(id: string, s: Serveur, t: number): void {
    for (const c of s.file.values()) {
      const limite = c.expireA + (c.remise ? DELAI_RETOUR_MS : 0);
      if (t >= limite) this.solderSansIssue(id, s, c);
    }
  }

  private solderSansIssue(id: string, s: Serveur, c: Commande): void {
    this.solder(id, s, c, c.remise ? 'sans_reponse' : 'expiree', null);
  }

  /** Issue d'une commande : sortie de la file, écrite au journal. */
  private solder(
    id: string,
    s: Serveur,
    c: Commande,
    etat: EtatCommande,
    detail: string | null,
  ): void {
    s.file.delete(c.id);
    this.noterIssue(id, c, etat, detail);
  }

  private noterIssue(
    id: string,
    c: Commande,
    etat: EtatCommande,
    detail: string | null,
  ): void {
    void this.noter({
      actorId: c.acteurId,
      action: 'console.issue',
      targetEntity: cible(id),
      metadata: {
        id: c.id,
        commande: masquerCommande(c.commande),
        issue: etat,
        ...(detail && { detail }),
      },
      source: 'system',
    });
  }

  // ──────────────────────────── Panel ────────────────────────────

  /** Serveurs que ce compte peut voir. */
  async lister(user: RequestUser): Promise<ListeConsole> {
    const { manque } = await this.compte(user);
    const t = Date.now();
    const connus = new Set([
      ...this.signature.serveursConnus,
      ...this.serveurs.keys(),
    ]);
    return {
      peutExecuter: manque === null,
      raison: manque,
      serveurs: [...connus]
        .filter((id) => voitServeur(user.role, id))
        .map((id) => ({
          id,
          ...this.presence(id, t),
          commandes: commandesProposees(user.role, id),
        })),
    };
  }

  /** Lignes nouvelles ; appeler cette route, c'est regarder. */
  lignes(role: Role, id: string, q: LignesConsoleQueryDto): LignesConsole {
    this.exigerVisible(role, id);
    const t = Date.now();
    this.regards.set(id, t);
    const s = this.serveurs.get(id);
    const apres = s && s.session === q.session ? (q.apres ?? 0) : 0;
    return {
      session: s?.session ?? null,
      ...this.presence(id, t),
      lignes: s?.lignes.filter((l) => l.n > apres) ?? [],
    };
  }

  /** Met une commande en file, après tous les contrôles (PANEL_V3 §6.3). */
  async envoyer(
    user: RequestUser,
    id: string,
    dto: EnvoyerCommandeDto,
  ): Promise<{ id: string; commande: string; expireA: number }> {
    this.exigerVisible(user.role, id);
    const { manque, pseudo } = await this.compte(user);
    if (manque) throw refusDoubleAuth(manque);

    const jugement = jugerCommande(user.role, id, dto.commande);
    if (!jugement.ok && jugement.motif === 'invalide') {
      throw new BadRequestException(jugement.message);
    }
    if (jugement.ok && jugement.confirmation && !dto.confirme) {
      throw new ConflictException({
        statusCode: 409,
        error: 'Conflict',
        code: 'CONFIRMATION_REQUISE',
        message: `« ${jugement.commande} » est une commande sensible : confirme pour l’envoyer.`,
      });
    }
    const attente = this.limiteur.prendre(user.sub, COMMANDES_PAR_MINUTE);
    if (attente > 0) {
      throw tropDeRequetes(
        `${COMMANDES_PAR_MINUTE} commandes par minute au plus : réessaie dans ${attente} s.`,
      );
    }
    if (!jugement.ok) {
      await this.noter({
        actorId: user.sub,
        action: 'console.refus',
        targetEntity: cible(id),
        metadata: { commande: masquerCommande(jugement.commande) },
        source: 'panel',
      });
      throw new ForbiddenException(jugement.message);
    }

    // Le journal d'abord : une commande qui n'y est pas ne part pas.
    const { session } = this.exigerPret(id);
    const commande: Commande = {
      id: randomUUID(),
      commande: jugement.commande,
      acteurId: user.sub,
      acteur: pseudo,
      proprietaire: user.role === Role.OWNER,
      expireA: 0,
      remise: false,
    };
    await this.inscrire(id, commande);
    try {
      // Le serveur a pu tomber, redémarrer ou se remplir pendant l'écriture.
      const s = this.exigerPret(id, session);
      commande.expireA = Date.now() + EXPIRATION_MS;
      s.file.set(commande.id, commande);
    } catch (e) {
      this.noterIssue(id, commande, 'expiree', null);
      throw e;
    }
    return {
      id: commande.id,
      commande: commande.commande,
      expireA: commande.expireA,
    };
  }

  /** Dernières commandes envoyées à ce serveur, de la plus récente à la plus ancienne. */
  async historique(
    role: Role,
    id: string,
    limite: number,
  ): Promise<{ commandes: CommandeEnvoyee[] }> {
    this.exigerVisible(role, id);
    // Les issues en cours d'écriture d'abord : sinon une commande soldée à
    // l'instant paraîtrait sans réponse.
    await this.journal;
    const envois = await this.prisma.auditLog.findMany({
      where: { action: 'console.commande', targetEntity: cible(id) },
      orderBy: { createdAt: 'desc' },
      take: limite,
      select: {
        metadata: true,
        createdAt: true,
        actor: { select: { minecraftUsername: true } },
      },
    });
    if (envois.length === 0) return { commandes: [] };
    const issues = await this.prisma.auditLog.findMany({
      where: {
        action: 'console.issue',
        targetEntity: cible(id),
        createdAt: { gte: envois[envois.length - 1].createdAt },
      },
      select: { metadata: true },
    });
    const parId = new Map(
      issues.map(({ metadata }) => {
        const m = metadata as unknown as MetaIssue;
        return [m.id, m] as const;
      }),
    );
    const file = this.serveurs.get(id)?.file;
    return {
      commandes: envois.map((e) => {
        const m = e.metadata as unknown as MetaCommande;
        const issue = parId.get(m.id);
        const enFile = file?.get(m.id);
        return {
          id: m.id,
          commande: m.commande,
          acteur: e.actor.minecraftUsername,
          t: e.createdAt.getTime(),
          etat:
            issue?.issue ??
            (enFile ? (enFile.remise ? 'remise' : 'attente') : 'sans_reponse'),
          detail: issue?.detail ?? null,
        };
      }),
    };
  }

  // ──────────────────────────── Outils ────────────────────────────

  /** 404 dans les deux cas : un compte n'apprend pas qu'un serveur existe. */
  private exigerVisible(role: Role, id: string): void {
    const connu =
      this.serveurs.has(id) || this.signature.serveursConnus.includes(id);
    if (!connu || !voitServeur(role, id)) {
      throw new NotFoundException('Serveur introuvable.');
    }
  }

  /** Serveur en ligne, de la session attendue, dont la file a de la place ; sinon lève. */
  private exigerPret(id: string, session?: string): Serveur {
    const s = this.serveurs.get(id);
    if (!s || Date.now() - s.derniereNouvelle >= EN_LIGNE_MS) {
      throw new ConflictException(
        'Ce serveur est hors ligne : la commande n’est pas partie.',
      );
    }
    if (session !== undefined && s.session !== session) {
      throw new ConflictException(
        'Ce serveur vient de redémarrer : la commande n’est pas partie.',
      );
    }
    if (s.file.size >= FILE_MAX) {
      throw tropDeRequetes(
        `${FILE_MAX} commandes attendent déjà ce serveur : réessaie dans un instant.`,
      );
    }
    return s;
  }

  private presence(id: string, t: number): Presence {
    const s = this.serveurs.get(id);
    return {
      enLigne: !!s && t - s.derniereNouvelle < EN_LIGNE_MS,
      derniereNouvelle: s?.derniereNouvelle ?? null,
      etat: s?.etat ?? null,
    };
  }

  /** Pseudo, et ce qui manque à cette session pour envoyer ; relus en base à chaque appel. */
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

  private noter(entree: LogInput): Promise<void> {
    this.journal = this.journal.then(() => this.audit.log(entree));
    return this.journal;
  }

  /** Écrit l'envoi au journal, ou lève 503. */
  private async inscrire(id: string, c: Commande): Promise<void> {
    const ecriture = this.journal.then(() =>
      this.audit.logStrict({
        actorId: c.acteurId,
        action: 'console.commande',
        targetEntity: cible(id),
        metadata: { id: c.id, commande: masquerCommande(c.commande) },
        source: 'panel',
      }),
    );
    // La suite du journal n'attend que la fin de cette écriture, réussie ou non.
    this.journal = ecriture.catch(() => undefined);
    try {
      await ecriture;
    } catch (e) {
      this.logger.error(`journal indisponible : ${(e as Error).message}`);
      throw new ServiceUnavailableException(
        'Journal indisponible : la commande n’est pas partie.',
      );
    }
  }
}

/** Ce que `console.commande` et `console.issue` écrivent au journal. */
interface MetaCommande {
  id: string;
  commande: string;
}
interface MetaIssue extends MetaCommande {
  issue: EtatCommande;
  detail?: string;
}

const cible = (serveur: string) => `console:${serveur}`;

const derniereLigne = (s: Serveur) => s.lignes[s.lignes.length - 1]?.n ?? 0;

const tropDeRequetes = (message: string) =>
  new HttpException(message, HttpStatus.TOO_MANY_REQUESTS);
