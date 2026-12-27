import {
  BadRequestException,
  ConflictException,
  HttpException,
  HttpStatus,
  Injectable,
  Logger,
  NotFoundException,
  ServiceUnavailableException,
  UnsupportedMediaTypeException,
} from '@nestjs/common';
import {
  Prisma,
  Role,
  TransfertEtat,
  type TransfertFichier,
  TransfertFin,
} from '@prisma/client';
import { mkdirSync } from 'node:fs';
import {
  open,
  readdir,
  rm,
  stat,
  statfs,
  type FileHandle,
} from 'node:fs/promises';
import type { IncomingMessage } from 'node:http';
import { join } from 'node:path';
import { aCapacite, gradesAyant, rangGrade } from '../auth/capacites';
import type { RequestUser } from '../auth/current-user.decorator';
import { manqueDoubleAuth, refusDoubleAuth } from '../auth/double-auth';
import { LimiteurDebit } from '../game/game-signature';
import { JournalServeurs } from '../pont/pont.journal';
import { PrismaService } from '../prisma/prisma.service';
import { WebhooksService } from '../webhooks/webhooks.service';
import type { CreerTransfertDto } from './dto/transferts.dto';
import {
  DISQUE_LIBRE_MIN,
  enClair,
  ENVOIS_PAR_HEURE,
  extension,
  HEURE_MS,
  HISTORIQUE_MS,
  INACTIF_MS,
  JOUR_MS,
  LIGNES_MAX,
  LIMITES,
  MP_PAR_HEURE,
  nettoyerNom,
  ORPHELIN_MS,
  PREPARATION_MS,
  refusFichiers,
  resolveTransfertsDir,
  tailleTotale,
  TOTAL_MAX,
} from './transferts.config';
import { recevoir, tailleDifferente } from './transferts.disque';

export interface Personne {
  id: string;
  pseudo: string;
  uuid: string | null;
  grade: Role;
}

export interface Fichier {
  id: string;
  nom: string;
  taille: number;
  sha256: string | null;
}

export interface Envoi {
  id: string;
  etat: TransfertEtat;
  fin: TransfertFin | null;
  message: string | null;
  equipe: boolean;
  envoyeLe: Date | null;
  expireLe: Date | null;
  effaceLe: Date | null;
  expediteur: Personne;
  /** Dans l'ordre où ils ont été annoncés. */
  fichiers: Fichier[];
  /**
   * `actif` : encore dans l'équipe et non banni ; sinon l'envoi ne l'attend plus.
   * `telechargeLe` : date où tout a été téléchargé.
   */
  destinataires: Array<
    Personne & {
      actif: boolean;
      telechargeLe: Date | null;
      confirmeLe: Date | null;
    }
  >;
  /** Null si ce compte n'est pas destinataire. */
  moi: { telecharges: string[]; confirmeLe: Date | null } | null;
}

export interface ListeTransferts {
  limites: typeof LIMITES;
  /** Octets en cours pour ce compte, préparations comprises. */
  utilise: number;
  recus: Envoi[];
  envoyes: Envoi[];
  /** Avec `transferts.gerer` : les envois qui ne le concernent pas. */
  autres?: Envoi[];
  total?: { utilise: number; max: number };
}

const { PREPARATION, DISPONIBLE, EFFACE } = TransfertEtat;

/** Membre du staff, non banni. */
export const ACTIF = {
  banned: false,
  role: { in: gradesAyant(['transferts.utiliser']) },
} satisfies Prisma.UserWhereInput;

export const COMPTE = {
  id: true,
  minecraftUsername: true,
  minecraftUuid: true,
  role: true,
  banned: true,
  discordUserId: true,
} satisfies Prisma.UserSelect;
type Compte = Prisma.UserGetPayload<{ select: typeof COMPTE }>;

const COMPLET = {
  expediteur: { select: COMPTE },
  fichiers: { orderBy: { ordre: 'asc' } },
  destinataires: {
    include: { user: { select: COMPTE } },
    orderBy: { user: { minecraftUsername: 'asc' } },
  },
} satisfies Prisma.TransfertInclude;
type Complet = Prisma.TransfertGetPayload<{ include: typeof COMPLET }>;

/** Un dépôt en cours : `fin` ne lève jamais. */
interface Depot {
  taille: number;
  couper: AbortController;
  fin: Promise<unknown>;
}

/**
 * Transferts de fichiers entre membres du staff : dépôt temporaire, effacé dès
 * que tout le monde a tout récupéré, ou au bout de 7 jours. Le droit d'entrer
 * est déjà contrôlé (RolesGuard, grade et bannissement relus en base) ; ici,
 * qui voit et touche quel envoi. Un envoi qui ne regarde pas le compte est
 * « introuvable », jamais « interdit ».
 */
@Injectable()
export class TransfertsService {
  private readonly logger = new Logger(TransfertsService.name);
  private readonly dossier = resolveTransfertsDir();
  /** Par fichier : un renvoi coupe le dépôt resté ouvert après une panne réseau. */
  private readonly depots = new Map<string, Depot>();
  /** Par envoi en préparation : heure du dernier dépôt. */
  private readonly activite = new Map<string, number>();
  private readonly limiteur = new LimiteurDebit(Date.now, HEURE_MS);

  constructor(
    private readonly prisma: PrismaService,
    private readonly journal: JournalServeurs,
    private readonly webhooks: WebhooksService,
  ) {
    mkdirSync(this.dossier, { recursive: true });
  }

  // ──────────────────────────── Lire ────────────────────────────

  async lister(user: RequestUser): Promise<ListeTransferts> {
    const moi = user.sub;
    const recent = new Date(Date.now() - HISTORIQUE_MS);
    const liste = async (where: Prisma.TransfertWhereInput) => {
      const envois = await this.prisma.transfert.findMany({
        where: {
          AND: [
            where,
            { OR: [{ etat: DISPONIBLE }, { effaceLe: { gt: recent } }] },
          ],
          // Une préparation, même effacée, ne se montre jamais.
          envoyeLe: { not: null },
        },
        include: COMPLET,
        orderBy: { envoyeLe: 'desc' },
        take: LIGNES_MAX,
      });
      return envois.map((t) => presenter(t, moi));
    };
    const gere = aCapacite(user.role, 'transferts.gerer');
    const desAutres = { expediteurId: { not: moi } };
    const pourMoi = { destinataires: { some: { userId: moi } } };
    const [occupe, recus, envoyes, autres] = await Promise.all([
      this.occupation(this.prisma, moi),
      liste({ ...desAutres, OR: [{ equipe: true }, pourMoi] }),
      liste({ expediteurId: moi }),
      gere && liste({ ...desAutres, equipe: false, NOT: pourMoi }),
    ]);
    return {
      limites: LIMITES,
      utilise: occupe.moi,
      recus,
      envoyes,
      ...(autres && {
        autres,
        total: { utilise: occupe.total, max: TOTAL_MAX },
      }),
    };
  }

  async destinataires(
    user: RequestUser,
  ): Promise<Array<Personne & { discord: boolean }>> {
    const comptes = await this.prisma.user.findMany({
      where: { ...ACTIF, id: { not: user.sub } },
      select: COMPTE,
    });
    return comptes
      .sort(
        (a, b) =>
          rangGrade(b.role) - rangGrade(a.role) ||
          a.minecraftUsername.localeCompare(b.minecraftUsername, 'fr'),
      )
      .map((u) => ({ ...personne(u), discord: u.discordUserId !== null }));
  }

  /** Pastille du menu : envois à récupérer, dont ceux qui partent sous 24 h. */
  async compteur(
    user: RequestUser,
  ): Promise<{ aRecuperer: number; bientot: number }> {
    const compter = (transfert: Prisma.TransfertWhereInput) =>
      this.prisma.transfertDestinataire.count({
        where: {
          userId: user.sub,
          confirmeLe: null,
          transfert: { etat: DISPONIBLE, ...transfert },
        },
      });
    const demain = new Date(Date.now() + JOUR_MS);
    const [aRecuperer, bientot] = await Promise.all([
      compter({}),
      compter({ expireLe: { lt: demain } }),
    ]);
    return { aRecuperer, bientot };
  }

  // ──────────────────────────── Envoyer ────────────────────────────

  /** Réserve la place et donne un id à chaque fichier ; les octets arrivent ensuite. */
  async creer(user: RequestUser, dto: CreerTransfertDto): Promise<Envoi> {
    const equipe = dto.equipe === true;
    const message = dto.message?.trim() || null;
    const fichiers = dto.fichiers.map(({ nom, taille }, ordre) => ({
      ordre,
      nom: nettoyerNom(nom),
      taille,
    }));
    const refus = refusFichiers(fichiers);
    if (refus) throw new BadRequestException(refus);
    if (message && message.length > LIMITES.messageMax) {
      throw new BadRequestException(
        `Message trop long : ${LIMITES.messageMax} caractères au plus.`,
      );
    }
    const ids = await this.exigerDestinataires(user, equipe, dto.destinataires);
    const attente = this.limiteur.prendre(
      `envoi:${user.sub}`,
      ENVOIS_PAR_HEURE,
    );
    if (attente > 0) {
      throw new HttpException(
        `${ENVOIS_PAR_HEURE} envois par heure au plus : réessaie dans ${attente} s.`,
        HttpStatus.TOO_MANY_REQUESTS,
      );
    }
    await this.exigerDoubleAuth(user, fichiers);
    const taille = tailleTotale(fichiers);
    await this.abandonnerInactives(user.sub);

    const envoi = await this.prisma.$transaction(async (tx) => {
      // Deux créations à la fois ne doivent pas prendre la même place.
      await tx.$executeRaw`SELECT pg_advisory_xact_lock(hashtext('transferts'))`;
      const occupe = await this.occupation(tx, user.sub);
      if (occupe.moi + taille > LIMITES.personneMax) {
        throw new ConflictException(
          `Tu as déjà ${enClair(occupe.moi)} en cours, pour ${enClair(LIMITES.personneMax)} au plus. Retire un envoi, ou attends qu’il soit récupéré.`,
        );
      }
      // Les fichiers attendus n'ont encore rien pris sur le disque.
      const libre = (await this.placeLibre()) - occupe.attendu - taille;
      if (occupe.total + taille > TOTAL_MAX || libre < DISQUE_LIBRE_MIN)
        throw new ConflictException(PLEIN);
      return tx.transfert.create({
        data: {
          expediteurId: user.sub,
          message,
          equipe,
          fichiers: { create: fichiers },
          destinataires: { create: ids.map((userId) => ({ userId })) },
        },
        include: COMPLET,
      });
    });
    return presenter(envoi, user.sub);
  }

  /** Page fermée en route : ce qui n'avance plus ne garde pas la place de son auteur. */
  private async abandonnerInactives(expediteurId: string): Promise<void> {
    const envois = await this.prisma.transfert.findMany({
      where: { expediteurId, etat: PREPARATION },
      include: COMPLET,
    });
    for (const t of envois) {
      const vu = this.activite.get(t.id) ?? t.createdAt.getTime();
      if (
        Date.now() - vu > INACTIF_MS &&
        !t.fichiers.some((f) => this.depots.has(f.id))
      )
        await this.effacerSeul(t, 'ABANDONNE');
    }
  }

  /** Reçoit un fichier. Permis à nouveau tant que l'envoi est en préparation. */
  async deposer(
    user: RequestUser,
    id: string,
    fid: string,
    corps: IncomingMessage,
  ): Promise<Fichier> {
    const f = await this.prisma.transfertFichier.findFirst({
      where: {
        id: fid,
        transfertId: id,
        transfert: { expediteurId: user.sub },
      },
      include: { transfert: true },
    });
    if (!f) throw introuvable();
    if (f.transfert.etat !== PREPARATION) throw dejaParti();
    this.activite.set(id, Date.now());
    const { 'content-type': type, 'content-length': annonce } = corps.headers;
    // Un corps en application/json aurait déjà été avalé par le parseur de main.ts.
    if (type !== 'application/octet-stream') {
      throw new UnsupportedMediaTypeException(
        'Le fichier doit être envoyé en application/octet-stream.',
      );
    }
    if (annonce && Number(annonce) !== f.taille) throw tailleDifferente(f.nom);
    await this.exigerDoubleAuth(user, [f]);
    const libre = await this.placeLibre().catch((err: Error) => {
      throw this.nonRecu(f, err);
    });

    // Rien n'attend d'ici à l'inscription : deux dépôts simultanés se comptent
    // l'un l'autre, en entier même s'ils sont déjà en partie sur le disque.
    const precedent = this.depots.get(fid);
    const autres = [...this.depots.values()].filter((d) => d !== precedent);
    if (libre - tailleTotale(autres) - f.taille < DISQUE_LIBRE_MIN)
      throw new ServiceUnavailableException(PLEIN);
    precedent?.couper.abort();
    const couper = new AbortController();
    const ecriture = Promise.resolve(precedent?.fin).then(() =>
      this.ecrire(f, corps, couper.signal),
    );
    const depot = {
      taille: f.taille,
      couper,
      fin: ecriture.catch(() => undefined),
    };
    this.depots.set(fid, depot);
    try {
      return await ecriture;
    } finally {
      if (this.depots.get(fid) === depot) this.depots.delete(fid);
      this.activite.set(id, Date.now());
    }
  }

  private async ecrire(
    f: TransfertFichier,
    corps: IncomingMessage,
    signal: AbortSignal,
  ): Promise<Fichier> {
    const { id, nom, taille } = f;
    // Manquant le temps du renvoi : l'envoi ne peut pas partir pendant ce temps.
    if (!(await this.marquer(f, null))) throw dejaParti();
    let sha256: string;
    try {
      sha256 = await recevoir(corps, this.chemin(id), f, signal);
    } catch (err) {
      const cause: unknown = signal.aborted ? signal.reason : err;
      throw cause instanceof HttpException
        ? cause
        : this.nonRecu(f, cause as Error);
    }
    if (!(await this.marquer(f, sha256))) {
      // Retiré pendant ce temps.
      await this.supprimer(id);
      throw dejaParti();
    }
    return { id, nom, taille, sha256 };
  }

  /** Reçu, ou de nouveau attendu (null). Faux si l'envoi n'est plus en préparation. */
  private async marquer(
    { id, transfertId }: TransfertFichier,
    sha256: string | null,
  ): Promise<boolean> {
    const recuLe = sha256 ? new Date() : null;
    return this.siEncore(transfertId, PREPARATION, async (tx) => {
      const { count } = await tx.transfertFichier.updateMany({
        where: { id },
        data: { recuLe, sha256 },
      });
      return count === 1;
    });
  }

  /** Coupure ou panne, pas un refus : 503, le panel propose de réessayer. */
  private nonRecu({ id, nom }: TransfertFichier, err: Error): HttpException {
    this.logger.warn(`fichier ${id} non reçu : ${err.message}`);
    return new ServiceUnavailableException(
      `« ${nom} » n’a pas pu être reçu en entier. Réessaie dans un instant.`,
    );
  }

  /** Rend l'envoi disponible pour 7 jours et prévient les destinataires. */
  async envoyer(user: RequestUser, id: string): Promise<Envoi> {
    const t = await this.trouver({ id, expediteurId: user.sub });
    const envoyeLe = new Date();
    const expireLe = new Date(envoyeLe.getTime() + LIMITES.jours * JOUR_MS);
    const parti = await this.siEncore(id, PREPARATION, async (tx) => {
      const { count } = await tx.transfert.updateMany({
        where: { id, fichiers: { every: { recuLe: { not: null } } } },
        data: { etat: DISPONIBLE, envoyeLe, expireLe },
      });
      if (count === 0) {
        throw new ConflictException(
          'Il manque un fichier. Renvoie-le avant de terminer.',
        );
      }
      return true;
    });
    if (!parti) throw dejaParti();
    void this.journal.noter({
      actorId: user.sub,
      action: 'transfert.envoi',
      targetEntity: cible(id),
      metadata: {
        ...resume(t),
        equipe: t.equipe,
        destinataires: t.destinataires.length,
      },
      source: 'panel',
    });
    void this.prevenir(t, expireLe);
    return this.relire(id, user.sub);
  }

  /** Un MP par destinataire, l'un après l'autre ; un refus n'empêche rien, la pastille reste. */
  private async prevenir(t: Complet, expireLe: Date): Promise<void> {
    for (const { user } of t.destinataires) {
      if (!estActif(user) || !user.discordUserId) continue;
      const cle = `mp:${t.expediteurId}:${user.id}`;
      if (this.limiteur.prendre(cle, MP_PAR_HEURE) > 0) continue;
      await this.webhooks.transfert({
        discordUserId: user.discordUserId,
        fromPseudo: t.expediteur.minecraftUsername,
        fichiers: t.fichiers.map((f) => f.nom),
        expireLe: expireLe.toISOString(),
      });
    }
  }

  // ──────────────────────────── Récupérer ────────────────────────────

  /** Ouvre un fichier pour son expéditeur ou un destinataire, personne d'autre. */
  async ouvrir(
    user: RequestUser,
    id: string,
    fid: string,
  ): Promise<{ fichier: FileHandle; nom: string; taille: number }> {
    const f = await this.prisma.transfertFichier.findFirst({
      where: {
        id: fid,
        transfertId: id,
        transfert: {
          etat: DISPONIBLE,
          OR: [
            { equipe: true },
            { expediteurId: user.sub },
            { destinataires: { some: { userId: user.sub } } },
          ],
        },
      },
    });
    if (!f) throw introuvable();
    const fichier = await open(this.chemin(f.id)).catch(() => {
      throw introuvable();
    });
    return { fichier, nom: f.nom, taille: f.taille };
  }

  /** Le fichier est parti jusqu'au bout. Sans effet pour qui n'est pas destinataire. */
  async noterTelechargement(
    user: RequestUser,
    id: string,
    fid: string,
  ): Promise<void> {
    const moi = { transfertId: id, userId: user.sub };
    const { count } = await this.prisma.transfertDestinataire.updateMany({
      where: { ...moi, NOT: { telecharges: { has: fid } } },
      data: { telecharges: { push: fid } },
    });
    if (count === 0) return;
    const t = await this.trouver({ id });
    const d = t.destinataires.find((x) => x.userId === user.sub);
    if (d && aTout(t, d)) {
      await this.prisma.transfertDestinataire.updateMany({
        where: moi,
        data: { telechargeLe: new Date() },
      });
    }
  }

  /** « J'ai tout récupéré » : le dernier à le dire efface les fichiers. */
  async confirmer(user: RequestUser, id: string): Promise<Envoi> {
    const t = await this.trouver({
      id,
      envoyeLe: { not: null },
      destinataires: { some: { userId: user.sub } },
    });
    const d = t.destinataires.find((x) => x.userId === user.sub)!;
    if (d.confirmeLe) return presenter(t, user.sub);
    if (t.etat === EFFACE) {
      throw new ConflictException('Ces fichiers ont déjà été effacés.');
    }
    if (!aTout(t, d)) {
      throw new ConflictException(
        'Télécharge d’abord chaque fichier jusqu’au bout.',
      );
    }
    await this.prisma.transfertDestinataire.updateMany({
      where: { transfertId: id, userId: user.sub, confirmeLe: null },
      data: { confirmeLe: new Date() },
    });
    // Relu après l'écriture : de deux confirmations au même instant, l'une au moins voit l'autre.
    await this.effacerSiRecupere(await this.trouver({ id }));
    return this.relire(id, user.sub);
  }

  // ──────────────────────────── Effacer ────────────────────────────

  /** Retrait par l'expéditeur, ou par qui gère les transferts (au journal). */
  async retirer(user: RequestUser, id: string): Promise<{ ok: true }> {
    const t = await this.trouver({
      id,
      ...(!aCapacite(user.role, 'transferts.gerer') && {
        expediteurId: user.sub,
      }),
    });
    if (t.etat === EFFACE) return { ok: true };
    const fin = t.etat === PREPARATION ? 'ABANDONNE' : 'RETIRE';
    if (!(await this.effacer(t, fin))) {
      if ((await this.trouver({ id })).etat === t.etat) {
        throw new ServiceUnavailableException(
          'Les fichiers n’ont pas pu être effacés. Réessaie dans un instant.',
        );
      }
      // Parti ou effacé au même instant : à reprendre dans son nouvel état.
      return this.retirer(user, id);
    }
    if (t.expediteurId !== user.sub) {
      void this.journal.noter({
        actorId: user.sub,
        action: 'transfert.retrait',
        targetUserId: t.expediteurId,
        targetEntity: cible(id),
        metadata: resume(t),
        source: 'panel',
      });
    }
    return { ok: true };
  }

  /**
   * Toutes les heures : envois expirés, préparations abandonnées, envois que
   * tous ont récupérés (rattrapage : effacement manqué, membre parti de
   * l'équipe), puis fichiers que rien ne réclame. Renvoie le nombre d'envois
   * effacés.
   */
  async purger(maintenant = new Date()): Promise<number> {
    const hier = new Date(maintenant.getTime() - PREPARATION_MS);
    const envois = await this.prisma.transfert.findMany({
      where: {
        OR: [
          { etat: DISPONIBLE },
          { etat: PREPARATION, createdAt: { lte: hier } },
        ],
      },
      include: COMPLET,
    });
    let n = 0;
    for (const t of envois) {
      let efface: boolean;
      if (t.etat === PREPARATION)
        efface = await this.effacerSeul(t, 'ABANDONNE');
      else if (t.expireLe! <= maintenant)
        efface = await this.effacerSeul(t, 'EXPIRE');
      else efface = await this.effacerSiRecupere(t);
      if (efface) n++;
    }
    await this.effacerOrphelins(maintenant);
    return n;
  }

  /** Efface si tous les destinataires encore dans l'équipe ont confirmé. */
  private async effacerSiRecupere(t: Complet): Promise<boolean> {
    const { destinataires } = t;
    if (
      !destinataires.some((d) => d.confirmeLe) ||
      destinataires.some((d) => !d.confirmeLe && estActif(d.user))
    )
      return false;
    return this.effacerSeul(t, 'RECUPERE');
  }

  /** Effacement automatique, au journal au nom de l'expéditeur. */
  private async effacerSeul(t: Complet, fin: TransfertFin): Promise<boolean> {
    if (!(await this.effacer(t, fin))) return false;
    void this.journal.noter({
      actorId: t.expediteurId,
      action: 'transfert.effacement',
      targetEntity: cible(t.id),
      metadata: { ...resume(t), cause: fin },
      source: 'system',
    });
    return true;
  }

  /**
   * Les fichiers d'abord : l'envoi n'est « effacé » que s'ils ont disparu,
   * sinon la purge réessaiera. Faux si un fichier résiste, ou si l'envoi a
   * changé d'état depuis sa lecture. Les dépôts en cours sont coupés : au
   * retour, il n'en reste rien.
   */
  private async effacer(t: Complet, fin: TransfertFin): Promise<boolean> {
    const efface = await this.siEncore(t.id, t.etat, async (tx) => {
      const faits = await Promise.all(
        t.fichiers.map((f) => this.supprimer(f.id)),
      );
      if (faits.includes(false)) return false;
      await tx.transfert.updateMany({
        where: { id: t.id },
        data: { etat: EFFACE, fin, effaceLe: new Date() },
      });
      return true;
    });
    if (!efface) return false;
    // Hors de la transaction : un dépôt qui finit attend lui aussi la ligne.
    const depots = t.fichiers.flatMap((f) => this.depots.get(f.id) ?? []);
    for (const d of depots) d.couper.abort(dejaParti());
    await Promise.all(depots.map((d) => d.fin));
    this.activite.delete(t.id);
    return true;
  }

  /**
   * Départ, dépôts et effacement d'un même envoi passent l'un après l'autre :
   * sa ligne reste verrouillée le temps de `faire`. Faux, sans rien faire,
   * s'il n'est plus dans l'état attendu.
   */
  private siEncore(
    id: string,
    etat: TransfertEtat,
    faire: (tx: Prisma.TransactionClient) => Promise<boolean>,
  ): Promise<boolean> {
    return this.prisma.$transaction(async (tx) => {
      const [t] = await tx.$queryRaw<
        Array<{ etat: string }>
      >`SELECT "etat"::text FROM "Transfert" WHERE "id" = ${id} FOR UPDATE`;
      return t?.etat === etat && faire(tx);
    });
  }

  /** Reste d'un dépôt coupé, ou fichier d'un envoi effacé. */
  private async effacerOrphelins(maintenant: Date): Promise<void> {
    const noms = await readdir(this.dossier);
    const enCours = await this.prisma.transfertFichier.findMany({
      where: { transfert: { etat: { not: EFFACE } } },
      select: { id: true },
    });
    const gardes = new Set(enCours.map((f) => f.id));
    for (const nom of noms) {
      if (gardes.has(nom)) continue;
      const infos = await stat(this.chemin(nom)).catch(() => null);
      if (infos && maintenant.getTime() - infos.mtimeMs > ORPHELIN_MS)
        await this.supprimer(nom);
    }
  }

  /** Vrai si le fichier n'est plus sur le disque. Ne lève jamais. */
  private async supprimer(nom: string): Promise<boolean> {
    try {
      await rm(this.chemin(nom), { force: true });
      return true;
    } catch (err) {
      this.logger.error(`effacement impossible : ${(err as Error).message}`);
      return false;
    }
  }

  // ──────────────────────────── Outils ────────────────────────────

  /** `nom` : un id de la base ou un nom lu dans le dossier, jamais un texte du client. */
  private chemin(nom: string): string {
    return join(this.dossier, nom);
  }

  private async trouver(where: Prisma.TransfertWhereInput): Promise<Complet> {
    const t = await this.prisma.transfert.findFirst({
      where,
      include: COMPLET,
    });
    if (!t) throw introuvable();
    return t;
  }

  private async relire(id: string, moi: string): Promise<Envoi> {
    return presenter(await this.trouver({ id }), moi);
  }

  /** Octets réservés ou présents, pour ce compte et pour tous ; `attendu` : pas encore reçus. */
  private async occupation(
    db: Prisma.TransactionClient,
    userId: string,
  ): Promise<{ moi: number; total: number; attendu: number }> {
    const fichiers = await db.transfertFichier.findMany({
      where: { transfert: { etat: { not: EFFACE } } },
      select: {
        taille: true,
        recuLe: true,
        transfert: { select: { expediteurId: true } },
      },
    });
    return {
      moi: tailleTotale(
        fichiers.filter((f) => f.transfert.expediteurId === userId),
      ),
      total: tailleTotale(fichiers),
      attendu: tailleTotale(fichiers.filter((f) => !f.recuLe)),
    };
  }

  /** Ids des destinataires, contrôlés ; aucun pour un envoi à toute l'équipe. */
  private async exigerDestinataires(
    user: RequestUser,
    equipe: boolean,
    demandes: string[] = [],
  ): Promise<string[]> {
    const ids = [...new Set(demandes)];
    const refus = (message: string) => new BadRequestException(message);
    if (equipe && ids.length > 0)
      throw refus('Choisis des destinataires ou toute l’équipe, pas les deux.');
    if (equipe) return [];
    if (ids.length === 0) throw refus('Choisis au moins un destinataire.');
    if (ids.length > LIMITES.destinatairesMax)
      throw refus(`${LIMITES.destinatairesMax} destinataires au plus.`);
    if (ids.includes(user.sub))
      throw refus('Tu ne peux pas t’envoyer des fichiers à toi-même.');
    const trouves = await this.prisma.user.count({
      where: { ...ACTIF, id: { in: ids } },
    });
    if (trouves !== ids.length)
      throw refus(
        'Un destinataire ne fait plus partie de l’équipe. Recharge la page.',
      );
    return ids;
  }

  /** Un `.jar` s'exécute chez les autres : code à six chiffres exigé, refus au journal. */
  private async exigerDoubleAuth(
    user: RequestUser,
    fichiers: ReadonlyArray<{ nom: string }>,
  ): Promise<void> {
    const jars = fichiers.filter((f) => extension(f.nom) === 'jar');
    if (jars.length === 0) return;
    const compte = await this.prisma.user.findUnique({
      where: { id: user.sub },
      select: { twoFactorEnabled: true },
    });
    const manque = manqueDoubleAuth(user, compte?.twoFactorEnabled ?? false);
    if (!manque) return;
    void this.journal.noter({
      actorId: user.sub,
      action: 'transfert.jar.refus',
      metadata: { fichiers: jars.map((f) => f.nom), raison: manque },
      source: 'panel',
    });
    throw refusDoubleAuth(manque);
  }

  private async placeLibre(): Promise<number> {
    const { bavail, bsize } = await statfs(this.dossier);
    return bavail * bsize;
  }
}

const cible = (id: string) => `transfert:${id}`;

const introuvable = () =>
  new NotFoundException('Ces fichiers ne sont plus disponibles.');

const dejaParti = () =>
  new ConflictException('Cet envoi n’est plus en préparation.');

const PLEIN =
  'L’espace de transfert est plein pour le moment. Réessaie plus tard.';

function estActif(u: Compte): boolean {
  return !u.banned && aCapacite(u.role, 'transferts.utiliser');
}

/** Ce destinataire a téléchargé chaque fichier. */
function aTout(
  t: Complet,
  { telecharges }: Complet['destinataires'][number],
): boolean {
  return t.fichiers.every((f) => telecharges.includes(f.id));
}

/**
 * Au journal : des nombres, ni noms de fichiers ni destinataires. Il s'ouvre à
 * des grades sans `transferts.gerer`, qui ne voient pas les envois des autres.
 */
function resume(t: Complet) {
  return {
    fichiers: t.fichiers.length,
    taille: tailleTotale(t.fichiers),
  };
}

export function personne(u: Compte): Personne {
  return {
    id: u.id,
    pseudo: u.minecraftUsername,
    uuid: u.minecraftUuid,
    grade: u.role,
  };
}

function presenter(t: Complet, moi: string): Envoi {
  const mien = t.destinataires.find((d) => d.userId === moi);
  return {
    id: t.id,
    etat: t.etat,
    fin: t.fin,
    message: t.message,
    equipe: t.equipe,
    envoyeLe: t.envoyeLe,
    expireLe: t.expireLe,
    effaceLe: t.effaceLe,
    expediteur: personne(t.expediteur),
    fichiers: t.fichiers.map(({ id, nom, taille, sha256 }) => ({
      id,
      nom,
      taille,
      sha256,
    })),
    destinataires: t.destinataires.map((d) => ({
      ...personne(d.user),
      actif: estActif(d.user),
      telechargeLe: d.telechargeLe,
      confirmeLe: d.confirmeLe,
    })),
    moi: mien
      ? { telecharges: mien.telecharges, confirmeLe: mien.confirmeLe }
      : null,
  };
}
