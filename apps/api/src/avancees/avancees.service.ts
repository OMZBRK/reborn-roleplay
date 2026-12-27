import {
  BadRequestException,
  ConflictException,
  ForbiddenException,
  Injectable,
  Logger,
  NotFoundException,
  PayloadTooLargeException,
} from '@nestjs/common';
import { Prisma } from '@prisma/client';
import { mkdirSync } from 'node:fs';
import { rm, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { aCapacite, rangGrade } from '../auth/capacites';
import type { RequestUser } from '../auth/current-user.decorator';
import { JournalServeurs } from '../pont/pont.journal';
import { PrismaService } from '../prisma/prisma.service';
import {
  generateStaffMediaId,
  sniffImageMime,
} from '../staff-messages/staff-media.config';
import {
  ACTIF,
  COMPTE,
  type Fichier,
  type Personne,
  personne,
  TransfertsService,
} from '../transferts/transferts.service';
import {
  adresseMiniature,
  LIMITES,
  RECENTES,
  resolveAvanceesDir,
} from './avancees.config';
import type { RealisationDto } from './dto/avancees.dto';

export interface Realisation {
  id: string;
  titre: string;
  creeLe: Date;
  /** Adresse signée. Reste après l'effacement des fichiers. */
  miniature: string | null;
  /** Vide, comme les deux champs suivants, quand l'envoi n'est plus disponible. */
  fichiers: Array<Omit<Fichier, 'sha256'>>;
  envoiId: string | null;
  expireLe: Date | null;
}

export interface Membre extends Personne {
  /** Vide : rien en cours. */
  texte: string;
  depuis: Date | null;
  /** Les plus récentes ; une de plus que sur la carte, qui sait ainsi s'il en reste. */
  realisations: Realisation[];
}

export interface ListeAvancees {
  moi: Membre;
  equipe: Membre[];
  limites: typeof LIMITES;
}

const AVEC_ENVOI = {
  transfert: {
    select: {
      id: true,
      etat: true,
      expireLe: true,
      fichiers: {
        select: { id: true, nom: true, taille: true },
        orderBy: { ordre: 'asc' },
      },
    },
  },
} satisfies Prisma.RealisationInclude;
type AvecEnvoi = Prisma.RealisationGetPayload<{ include: typeof AVEC_ENVOI }>;

/**
 * Avancées de l'équipe : une phrase par membre du staff, et ses réalisations.
 * Les fichiers d'une réalisation sont un envoi du dépôt temporaire à toute
 * l'équipe : ils partent au bout de 7 jours, le titre et la miniature restent.
 */
@Injectable()
export class AvanceesService {
  private readonly logger = new Logger(AvanceesService.name);
  private readonly dossier = resolveAvanceesDir();

  constructor(
    private readonly prisma: PrismaService,
    private readonly journal: JournalServeurs,
    private readonly transferts: TransfertsService,
  ) {
    mkdirSync(this.dossier, { recursive: true });
  }

  /** D'abord ceux qui ont un texte, du plus récent au plus ancien, puis par rang et pseudo. */
  async lister(user: RequestUser): Promise<ListeAvancees> {
    const tous = await this.membres();
    return {
      moi: tous.find((m) => m.id === user.sub)!,
      equipe: tous
        .filter((m) => m.id !== user.sub)
        .sort(
          (a, b) =>
            Number(b.depuis) - Number(a.depuis) ||
            rangGrade(b.grade) - rangGrade(a.grade) ||
            a.pseudo.localeCompare(b.pseudo, 'fr'),
        ),
      limites: LIMITES,
    };
  }

  /** Toutes celles d'un membre du staff, de la plus récente à la plus ancienne. */
  async realisations(userId: string): Promise<Realisation[]> {
    const realisations = await this.prisma.realisation.findMany({
      where: { userId, user: ACTIF },
      include: AVEC_ENVOI,
      orderBy: { createdAt: 'desc' },
    });
    return realisations.map(presenter);
  }

  /** Mon texte. `depuis` ne change que si le texte change. */
  async ecrire(user: RequestUser, brut: string): Promise<Membre> {
    const texte = brut.trim();
    if (texte.length > LIMITES.texteMax)
      throw new BadRequestException(
        `Texte trop long : ${LIMITES.texteMax} caractères au plus.`,
      );
    const userId = user.sub;
    const avant = await this.prisma.avancee.findUnique({ where: { userId } });
    if (texte !== (avant?.texte ?? ''))
      await this.prisma.avancee.upsert({
        where: { userId },
        create: { userId, texte },
        update: { texte, depuis: new Date() },
      });
    const [moi] = await this.membres({ id: userId });
    return moi;
  }

  /** Joint un de mes envois à toute l'équipe, encore disponible et jamais joint. */
  async joindre(
    user: RequestUser,
    dto: RealisationDto,
    image?: Buffer,
  ): Promise<Realisation> {
    const userId = user.sub;
    const titre = dto.titre.trim();
    if (!titre)
      throw new BadRequestException('Donne un titre à ta réalisation.');
    if (titre.length > LIMITES.titreMax)
      throw new BadRequestException(
        `Titre trop long : ${LIMITES.titreMax} caractères au plus.`,
      );
    const envoi = await this.prisma.transfert.findFirst({
      where: {
        id: dto.envoiId,
        expediteurId: userId,
        equipe: true,
        etat: 'DISPONIBLE',
      },
    });
    if (!envoi)
      throw new NotFoundException('Ces fichiers ne sont plus disponibles.');

    const miniature = image ? await this.ranger(image) : null;
    let cree: AvecEnvoi;
    try {
      cree = await this.prisma.realisation.create({
        data: { userId, titre, miniature, transfertId: envoi.id },
        include: AVEC_ENVOI,
      });
    } catch (err) {
      await this.effacerMiniature(miniature);
      if (
        err instanceof Prisma.PrismaClientKnownRequestError &&
        err.code === 'P2002'
      )
        throw new ConflictException(
          'Ces fichiers sont déjà joints à une réalisation.',
        );
      throw err;
    }

    const enTrop = await this.prisma.realisation.findMany({
      where: { userId },
      orderBy: { createdAt: 'desc' },
      skip: LIMITES.parMembre,
    });
    for (const r of enTrop) await this.effacer(r);
    return presenter(cree);
  }

  /** La mienne, ou celle d'un autre pour qui gère les grades (au journal). L'envoi part avec. */
  async retirer(user: RequestUser, id: string): Promise<{ ok: true }> {
    const r = await this.prisma.realisation.findUnique({ where: { id } });
    if (!r) throw new NotFoundException('Cette réalisation n’existe plus.');
    const mienne = r.userId === user.sub;
    if (!mienne && !aCapacite(user.role, 'grades.changer'))
      throw new ForbiddenException(
        'Tu ne peux retirer que tes propres réalisations.',
      );
    // L'envoi d'abord : s'il résiste, la réalisation reste et on peut réessayer.
    if (r.transfertId) await this.transferts.retirer(user, r.transfertId);
    if ((await this.effacer(r)) && !mienne) {
      void this.journal.noter({
        actorId: user.sub,
        action: 'avancees.retrait',
        targetUserId: r.userId,
        targetEntity: `realisation:${id}`,
        metadata: { titre: r.titre },
        source: 'panel',
      });
    }
    return { ok: true };
  }

  /** `nom` : un nom de miniature signé ou lu en base, jamais un texte du client. */
  chemin(nom: string): string {
    return join(this.dossier, nom);
  }

  private async membres(where?: Prisma.UserWhereInput): Promise<Membre[]> {
    const comptes = await this.prisma.user.findMany({
      where: { ...ACTIF, ...where },
      select: {
        ...COMPTE,
        avancee: true,
        realisations: {
          include: AVEC_ENVOI,
          orderBy: { createdAt: 'desc' },
          take: RECENTES + 1,
        },
      },
    });
    return comptes.map((u) => ({
      ...personne(u),
      texte: u.avancee?.texte ?? '',
      depuis: u.avancee?.texte ? u.avancee.depuis : null,
      realisations: u.realisations.map(presenter),
    }));
  }

  /** Écrit la miniature, contrôlée à ses octets, et rend son nom. */
  private async ranger(image: Buffer): Promise<string> {
    if (image.length > LIMITES.miniatureMax)
      throw new PayloadTooLargeException(
        `Miniature trop lourde : ${LIMITES.miniatureMax / 1024} Ko au plus.`,
      );
    const mime = sniffImageMime(image);
    if (!mime)
      throw new BadRequestException('La miniature n’est pas une image.');
    const nom = generateStaffMediaId(mime);
    await writeFile(this.chemin(nom), image);
    return nom;
  }

  /** Faux si elle avait déjà disparu. */
  private async effacer(r: {
    id: string;
    miniature: string | null;
  }): Promise<boolean> {
    const { count } = await this.prisma.realisation.deleteMany({
      where: { id: r.id },
    });
    await this.effacerMiniature(r.miniature);
    return count === 1;
  }

  private async effacerMiniature(nom: string | null): Promise<void> {
    if (!nom) return;
    await rm(this.chemin(nom), { force: true }).catch((err: Error) =>
      this.logger.error(`miniature non effacée : ${err.message}`),
    );
  }
}

function presenter(r: AvecEnvoi): Realisation {
  const envoi = r.transfert?.etat === 'DISPONIBLE' ? r.transfert : null;
  return {
    id: r.id,
    titre: r.titre,
    creeLe: r.createdAt,
    miniature: r.miniature && adresseMiniature(r.miniature),
    fichiers: envoi?.fichiers ?? [],
    envoiId: envoi?.id ?? null,
    expireLe: envoi?.expireLe ?? null,
  };
}
